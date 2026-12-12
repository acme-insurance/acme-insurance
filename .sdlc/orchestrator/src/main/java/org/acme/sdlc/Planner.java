package org.acme.sdlc;

import org.acme.sdlc.GitHub.Listed;
import org.acme.sdlc.Pipeline.Decision;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * The decision for every item in the pipeline. Loading an item takes several gh calls, so the planner loads items in
 * parallel, reuses an item it loaded earlier when GitHub lists it unchanged, and skips merged PRs that finished in an
 * earlier run and have not changed since.
 * <p>
 * A stale item can only make the plan pick a stage that run then refuses: run always loads its item again.
 */
final class Planner {

    /** gh processes at once: well under GitHub's secondary rate limits. */
    static final int PARALLELISM = 8;

    private final Supplier<List<Listed>> list;
    private final IntFunction<Item> load;
    private final Pipeline pipeline;
    private final Finished finished;
    private final Map<Integer, Loaded> loaded = new HashMap<>();

    private record Loaded(String updatedAt, Item item) {
    }

    Planner(Supplier<List<Listed>> list, IntFunction<Item> load, Pipeline pipeline, Finished finished) {
        this.list = list;
        this.load = load;
        this.pipeline = pipeline;
        this.finished = finished;
    }

    List<Decision> plan() {
        var listed = list.get().stream().filter(l -> !finished.contains(l.number(), l.updatedAt())).toList();
        var items = loadAll(listed);
        var decisions = new ArrayList<Decision>();
        for (int i = 0; i < listed.size(); i++) {
            var decision = pipeline.decide(items.get(i));
            if (decision.finished()) {
                finished.add(listed.get(i).number(), listed.get(i).updatedAt());
            }
            decisions.add(decision);
        }
        finished.save();
        return decisions;
    }

    /** Items in the order listed: reused when unchanged, loaded in parallel otherwise. */
    private List<Item> loadAll(List<Listed> listed) {
        var items = new ArrayList<Item>();
        var semaphore = new Semaphore(PARALLELISM);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<Item>>();
            for (var l : listed) {
                var cached = loaded.get(l.number());
                // CI results and the end of a dependency do not change updatedAt: load an open PR and a blocked issue again.
                if (cached != null && cached.updatedAt().equals(l.updatedAt()) && !(l.pr() && !l.merged())
                        && cached.item().openDependencies().isEmpty()) {
                    futures.add(CompletableFuture.completedFuture(cached.item()));
                } else {
                    futures.add(executor.submit(() -> {
                        semaphore.acquire();
                        try {
                            return load.apply(l.number());
                        } finally {
                            semaphore.release();
                        }
                    }));
                }
            }
            for (int i = 0; i < futures.size(); i++) {
                var item = join(futures.get(i));
                loaded.put(listed.get(i).number(), new Loaded(listed.get(i).updatedAt(), item));
                items.add(item);
            }
        }
        return items;
    }

    private static Item join(Future<Item> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while loading items", e);
        }
    }

    /**
     * Merged PRs on which nothing will run again, with the updatedAt they had then. A PR that changes after (a label
     * added, a comment) is planned again. Kept in a file between runs when file is not null.
     */
    static final class Finished {

        private final Path file;
        private final Map<Integer, String> entries = new TreeMap<>();
        private boolean dirty;

        Finished(Path file) {
            this.file = file;
            if (file != null && Files.exists(file)) {
                try {
                    for (var line : Files.readAllLines(file)) {
                        var parts = line.strip().split("\\s+");
                        if (parts.length == 2 && parts[0].matches("\\d+")) {
                            entries.put(Integer.parseInt(parts[0]), parts[1]);
                        }
                    }
                } catch (IOException e) {
                    // A broken cache only costs time: start from an empty one.
                    entries.clear();
                }
            }
        }

        boolean contains(int number, String updatedAt) {
            return updatedAt != null && !updatedAt.isEmpty() && updatedAt.equals(entries.get(number));
        }

        void add(int number, String updatedAt) {
            if (updatedAt != null && !updatedAt.isEmpty() && !updatedAt.equals(entries.put(number, updatedAt))) {
                dirty = true;
            }
        }

        void save() {
            if (file == null || !dirty) {
                return;
            }
            var text = new StringBuilder();
            entries.forEach((n, at) -> text.append(n).append(' ').append(at).append('\n'));
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, text);
                dirty = false;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
