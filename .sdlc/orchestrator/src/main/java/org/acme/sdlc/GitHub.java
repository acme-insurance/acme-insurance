package org.acme.sdlc;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.sdlc.Item.Ci;
import org.acme.sdlc.Item.Comment;
import org.acme.sdlc.Item.LabelEvent;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;


/**
 * Reads and writes issues and pull requests with the gh CLI, in the repository of the current directory.
 */
@ApplicationScoped
public class GitHub {

    private static final String REPO = "repos/{owner}/{repo}";

    /**
     * Waits between attempts of a gh call that failed for a transient reason. About two and a half minutes in all,
     * past the minute GitHub asks for after a secondary rate limit.
     */
    static final List<Duration> RETRY_DELAYS = List.of(Duration.ofSeconds(5), Duration.ofSeconds(15),
            Duration.ofSeconds(45), Duration.ofSeconds(90));

    /**
     * Failures where GitHub never acted on the request: safe to retry any call, a comment included.
     */
    private static final Pattern NOT_SENT = Pattern.compile(
            "TLS handshake timeout|connection refused|no such host|rate limit|HTTP 429", Pattern.CASE_INSENSITIVE);

    /**
     * Failures that can pass: safe to retry a call that does the same thing twice (a read, a label edit, a PATCH).
     */
    private static final Pattern TRANSIENT = Pattern.compile(NOT_SENT.pattern()
            + "|i/o timeout|connection reset|unexpected EOF|context deadline exceeded|Client\\.Timeout"
            + "|HTTP 5\\d\\d|status code:? 5\\d\\d|timed out after", Pattern.CASE_INSENSITIVE);

    /**
     * An item as listed: enough for status, not for a decision. updatedAt changes with labels, comments and pushes,
     * not with CI results.
     */
    public record Listed(int number, boolean pr, boolean merged, String title, Set<String> labels, String updatedAt) {
    }

    private final Shell shell;
    private final String token;

    public GitHub(Shell shell) {
        this.shell = shell;
        // Look for the token.
        if (System.getenv("BOT_GH_TOKEN") != null) {
            token = System.getenv("BOT_GH_TOKEN");
        } else {
            throw new IllegalStateException("No GitHub token found in BOT_GH_TOKEN");
        }
    }

    /**
     * Open issues with an sdlc: label and open pipeline PRs; with merged, also recently merged pipeline PRs.
     */
    public List<Listed> list(boolean merged) {
        var items = new ArrayList<Listed>();
        for (var i : json(gh("issue", "list", "--state", "open", "--limit", "500",
                "--json", "number,title,labels,updatedAt"))) {
            var labels = labels(i.path("labels"));
            if (labels.stream().anyMatch(l -> l.startsWith("sdlc:"))) {
                items.add(new Listed(i.path("number").asInt(), false, false, i.path("title").asString(), labels,
                        i.path("updatedAt").asString()));
            }
        }
        var states = new ArrayList<>(List.of("open"));
        if (merged) {
            states.add("merged");
        }
        for (var state : states) {
            // shortcut: only the 50 latest merged PRs are checked for follow-ups; raise if merges outpace the runs.
            for (var p : json(gh("pr", "list", "--state", state, "--limit", state.equals("open") ? "200" : "50",
                    "--json", "number,title,labels,headRefName,updatedAt"))) {
                if (p.path("headRefName").asString().startsWith("sdlc/")) {
                    items.add(new Listed(p.path("number").asInt(), true, state.equals("merged"),
                            p.path("title").asString(), labels(p.path("labels")), p.path("updatedAt").asString()));
                }
            }
        }
        return items;
    }

    /**
     * The repository's web address, such as https://github.com/acme-insurance/acme-insurance.
     */
    public String repoUrl() {
        return gh("repo", "view", "--json", "url", "--jq", ".url").strip();
    }

    public Item load(int number) {
        var issue = json(gh("api", REPO + "/issues/" + number));
        boolean pr = issue.has("pull_request");
        var events = new ArrayList<LabelEvent>();
        for (var e : lines(gh("api", "--paginate", REPO + "/issues/" + number + "/events",
                "--jq", ".[] | select(.event == \"labeled\") | {label: .label.name, actor: .actor.login, at: .created_at}"))) {
            events.add(new LabelEvent(e.path("label").asString(), e.path("actor").asString(), Instant.parse(e.path("at").asString())));
        }
        var comments = new ArrayList<Comment>();
        for (var c : lines(gh("api", "--paginate", REPO + "/issues/" + number + "/comments",
                "--jq", ".[] | {id, author: .user.login, body, at: .created_at}"))) {
            comments.add(new Comment(c.path("id").asLong(), c.path("author").asString(), c.path("body").asString(),
                    Instant.parse(c.path("at").asString())));
        }
        String branch = "";
        Ci ci = Ci.PENDING;
        int functionalLines = 0;
        boolean merged = false;
        if (pr) {
            var view = json(gh("pr", "view", String.valueOf(number), "--json", "headRefName,mergedAt,statusCheckRollup"));
            branch = view.path("headRefName").asString();
            merged = !view.path("mergedAt").isNull() && !view.path("mergedAt").asString().isEmpty();
            ci = Pipeline.ci(view.path("statusCheckRollup"));
            var changes = new HashMap<String, Integer>();
            for (var f : lines(gh("api", "--paginate", REPO + "/pulls/" + number + "/files",
                    "--jq", ".[] | {filename, changes}"))) {
                changes.put(f.path("filename").asString(), f.path("changes").asInt());
            }
            functionalLines = Pipeline.functionalLines(changes);
        }
        var labels = labels(issue.path("labels"));
        var openDependencies = new TreeSet<Integer>();
        if (labels.contains(Pipeline.READY)) {
            Pipeline.dependencies(issue.path("body").asString("")).stream()
                    .filter(n -> n != number && !done(n)).forEach(openDependencies::add);
        }
        return new Item(number, pr, issue.path("state").asString().equals("open"), merged, issue.path("title").asString(),
                branch, labels, events, comments, ci, functionalLines, openDependencies);
    }

    /** Whether a dependency is closed, or is the open parent of a split whose sub-issues are all closed. */
    private boolean done(int number) {
        try {
            var issue = json(gh("api", REPO + "/issues/" + number));
            var subIssues = issue.path("sub_issues_summary");
            int total = subIssues.path("total").asInt(0);
            return issue.path("state").asString().equals("closed")
                    || total > 0 && subIssues.path("completed").asInt(0) == total;
        } catch (Shell.Failed e) {
            // An unknown issue number must not stop the whole plan: the issue waits, and the report names the number.
            return false;
        }
    }

    /**
     * Posts the comments first, then moves the labels. A failed comment then leaves the item in its old state, so the
     * stage runs again; the other order could leave {@code sdlc:proposal-pending} with no proposal to approve.
     */
    public void apply(Pipeline.Outcome outcome) {
        outcome.comments().forEach(c -> comment(outcome.number(), c));
        var command = new ArrayList<>(List.of(outcome.pr() ? "pr" : "issue", "edit", String.valueOf(outcome.number())));
        if (outcome.state() != null) {
            command.addAll(List.of("--add-label", outcome.state()));
        }
        outcome.add().forEach(l -> command.addAll(List.of("--add-label", l)));
        outcome.remove().forEach(l -> command.addAll(List.of("--remove-label", l)));
        gh(command.toArray(new String[0]));
    }

    public void removeLabel(Item item, String label) {
        gh("issue", "edit", String.valueOf(item.number()), "--remove-label", label);
    }

    public void comment(int number, String body) {
        // A POST that failed after GitHub received it may have created the comment: retried only when never sent.
        gh(false, Duration.ofMinutes(2), body, "api", REPO + "/issues/" + number + "/comments", "-F", "body=@-");
    }

    /**
     * Adds one to a counter in the PR's hidden marker comment, creating the comment the first time.
     */
    public void bump(Item item, String counter) {
        var counters = new TreeMap<>(Pipeline.counters(item));
        counters.merge(counter, 1, Integer::sum);
        var body = Pipeline.countersBody(counters);
        var marker = item.comments().stream().filter(c -> c.body().startsWith(Pipeline.COUNTERS_MARKER)).findFirst();
        if (marker.isPresent()) {
            gh(true, Duration.ofMinutes(2), body, "api", "-X", "PATCH",
                    REPO + "/issues/comments/" + marker.get().id(), "-F", "body=@-");
        } else {
            comment(item.number(), body);
        }
    }

    private static Set<String> labels(JsonNode labels) {
        var names = new LinkedHashSet<String>();
        labels.forEach(l -> names.add(l.path("name").asString()));
        return names;
    }

    private static JsonNode json(String text) {
        return Json.MAPPER.readTree(text);
    }

    private static List<JsonNode> lines(String text) {
        return text.lines().filter(l -> !l.isBlank()).map(GitHub::json).toList();
    }

    /** Whether the file exists on the default branch, which every stage instance pulls. */
    public boolean hasFile(String path) {
        try {
            gh("api", "--silent", REPO + "/contents/" + path);
            return true;
        } catch (Shell.Failed e) {
            return false;
        }
    }

    /** The content of a file on the default branch. */
    public String file(String path) {
        return gh("api", "-H", "Accept: application/vnd.github.raw+json", REPO + "/contents/" + path);
    }

    private String gh(boolean idempotent, Duration timeout, String stdin, String... args) {
        var command = new ArrayList<>(List.of("gh"));
        command.addAll(List.of(args));
        return retrying(() -> shell.runWithEnv(Map.of("GH_TOKEN", token), timeout, stdin, command), idempotent,
                GitHub::sleep);
    }

    private String gh(String... args) {
        return gh(true, Duration.ofMinutes(2), null, args);
    }

    /**
     * Calls again after each of {@link #RETRY_DELAYS} while the call fails for a network error, a GitHub server
     * error or a rate limit; any other failure, such as a 404, is thrown at once. A call that is not idempotent is
     * retried only when the request never reached GitHub.
     */
    static <T> T retrying(Supplier<T> call, boolean idempotent, Consumer<Duration> sleep) {
        var retryable = idempotent ? TRANSIENT : NOT_SENT;
        for (int attempt = 0; ; attempt++) {
            try {
                return call.get();
            } catch (Shell.Failed e) {
                if (attempt == RETRY_DELAYS.size() || !retryable.matcher(e.getMessage() + "\n" + e.stderr()).find()) {
                    throw e;
                }
                var delay = RETRY_DELAYS.get(attempt);
                System.err.printf("%s; transient, retrying in %ds%n", e.getMessage(), delay.toSeconds());
                sleep.accept(delay);
            }
        }
    }

    private static void sleep(Duration delay) {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Shell.Failed("interrupted while waiting to retry gh");
        }
    }
}
