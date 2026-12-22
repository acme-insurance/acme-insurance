package org.acme.sdlc;

import tools.jackson.databind.JsonNode;
import org.acme.sdlc.Item.Ci;
import org.acme.sdlc.Item.Comment;
import org.acme.sdlc.Item.LabelEvent;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * The transition rules: what runs next for an item, and which labels and comments a stage's output leads to.
 * Pure: no GitHub, no agent. The commands feed it what GitHub reports and apply what it returns.
 */
public final class Pipeline {

    static final String NEEDS_TRIAGE = "sdlc:needs-triage";
    static final String PROPOSAL_PENDING = "sdlc:proposal-pending";
    static final String READY = "sdlc:ready";
    static final String IN_PROGRESS = "sdlc:in-progress";
    static final String CI_FAILED = "sdlc:ci-failed";
    static final String IN_REVIEW = "sdlc:in-review";
    static final String CHANGES_REQUESTED = "sdlc:changes-requested";
    static final String REVIEW_APPROVED = "sdlc:review-approved";
    static final String NEEDS_HUMAN = "sdlc:needs-human";
    static final List<String> STATES = List.of(NEEDS_TRIAGE, PROPOSAL_PENDING, READY, IN_PROGRESS, CI_FAILED,
            IN_REVIEW, CHANGES_REQUESTED, REVIEW_APPROVED, NEEDS_HUMAN);

    static final String PROPOSAL_APPROVED = "sdlc:proposal-approved";
    static final String AGENT_PROPOSED = "sdlc:agent-proposed";
    static final String FINISHED = "merged, follow-ups done";
    static final String ARCH_CHANGE = "sdlc:arch-change";
    static final String PAUSED = "sdlc:paused";
    static final List<String> HUMAN_ONLY = List.of(NEEDS_TRIAGE, PROPOSAL_APPROVED, ARCH_CHANGE);
    static final String TRIAGE_PREFIX = "sdlc:triage/";

    /** Stages in the order they run: finish work in flight before starting new work. */
    static final List<String> STAGES = List.of("escalate", "ci", "review", "rework", "ci-fix", "followups",
            "doc-update", "apply-proposal", "implement", "triage");
    /** Which runnable decision goes first: stage order, then item number. */
    static final Comparator<Decision> ORDER = Comparator
            .<Decision>comparingInt(d -> STAGES.indexOf(d.stage()))
            .thenComparingInt(d -> d.item().number());
    /** Stages that are plain code, not an agent. */
    static final Set<String> PLAIN_STAGES = Set.of("escalate", "ci");
    /** Stages counted in the PR's marker comment: caps for the first two, run-once for the others. */
    static final Set<String> COUNTED = Set.of("ci-fix", "rework", "followups", "doc-update");
    static final int CAP = 3;
    static final int MAX_FUNCTIONAL_LINES = 500;

    static final String PROPOSAL_MARKER = "<!-- sdlc:proposal sha=";
    static final String COUNTERS_MARKER = "<!-- sdlc:counters";

    private static final Set<String> PROPOSAL_VERDICTS = Set.of("ambiguous", "too-big", "no-dod");

    /** stage is null when nothing runs; reason says why either way. */
    public record Decision(Item item, String stage, String reason) {

        /** Nothing will ever run on this item again. */
        public boolean finished() {
            return stage == null && FINISHED.equals(reason);
        }
    }

    /** Labels and comments to apply to one item. Setting state removes the item's other state labels. */
    /** state is null when the item's state label does not change. */
    public record Outcome(int number, boolean pr, String state, Set<String> add, Set<String> remove, List<String> comments) {
    }

    /** A stage ended without the output it must produce. */
    public static final class BadOutput extends RuntimeException {
        BadOutput(String message) {
            super(message);
        }
    }

    private final Set<String> maintainers;
    private final String notify;

    public Pipeline(Set<String> maintainers, String notify) {
        this.maintainers = Set.copyOf(maintainers);
        this.notify = notify;
    }

    // --- what runs next

    public Decision decide(Item item) {
        var labels = new HashSet<>(item.labels());
        labels.removeAll(invalidHumanLabels(item));
        if (labels.contains(PAUSED)) {
            return waiting(item, "paused");
        }
        if (item.pr()) {
            return decidePr(item, labels);
        }
        if (!item.open()) {
            return waiting(item, "closed");
        }
        if (!admitted(item)) {
            return waiting(item, "not admitted: no maintainer added " + NEEDS_TRIAGE);
        }
        var state = state(labels);
        if (state.isEmpty()) {
            return waiting(item, "no state label");
        }
        return switch (state.get()) {
            case NEEDS_TRIAGE -> new Decision(item, "triage", "admitted by a maintainer");
            case PROPOSAL_PENDING -> currentProposal(item).isEmpty()
                    ? new Decision(item, "triage", "proposal pending but no proposal was posted since the last triage")
                    : !labels.contains(PROPOSAL_APPROVED)
                    ? waiting(item, "waiting for a maintainer to approve the proposal")
                    : approvalProblem(item)
                    .map(problem -> waiting(item, "approval does not count: " + problem))
                    .orElseGet(() -> new Decision(item, "apply-proposal", "proposal approved by a maintainer"));
            case READY -> item.openDependencies().isEmpty()
                    ? new Decision(item, "implement", "triage passed")
                    : waiting(item, "waiting for " + item.openDependencies().stream().sorted().map(n -> "#" + n)
                    .collect(Collectors.joining(", ")) + " to be done");
            default -> waiting(item, state.get());
        };
    }

    private Decision decidePr(Item item, Set<String> labels) {
        if (!item.branch().startsWith("sdlc/")) {
            return waiting(item, "not a pipeline branch");
        }
        var counters = counters(item);
        if (item.merged()) {
            if (!counters.containsKey("followups")) {
                return new Decision(item, "followups", "merged");
            }
            if (labels.contains(ARCH_CHANGE) && !counters.containsKey("doc-update")) {
                return new Decision(item, "doc-update", "merged with " + ARCH_CHANGE);
            }
            return waiting(item, FINISHED);
        }
        if (!item.open()) {
            return waiting(item, "closed");
        }
        var state = state(labels).orElse("no state label");
        int ciFixes = counters.getOrDefault("ci-fix", 0);
        int rounds = counters.getOrDefault("rework", 0);
        return switch (state) {
            case IN_PROGRESS -> switch (item.ci()) {
                case PENDING -> waiting(item, "waiting for CI");
                case FAILED -> new Decision(item, "ci", "CI red: to " + CI_FAILED);
                case PASSED -> new Decision(item, "ci", "CI green: to " + IN_REVIEW);
            };
            case CI_FAILED -> ciFixes >= CAP
                    ? new Decision(item, "escalate", "CI-fix cap reached (" + CAP + " attempts)")
                    : new Decision(item, "ci-fix", "CI red, attempt " + (ciFixes + 1) + "/" + CAP);
            case IN_REVIEW -> item.functionalLines() > MAX_FUNCTIONAL_LINES
                    ? new Decision(item, "escalate", "diff has " + item.functionalLines()
                    + " changed lines of functional code, over " + MAX_FUNCTIONAL_LINES)
                    : new Decision(item, "review", "CI green, " + item.functionalLines() + " functional lines");
            case CHANGES_REQUESTED -> rounds >= CAP
                    ? new Decision(item, "escalate", "review-round cap reached (" + CAP + " rounds)")
                    : new Decision(item, "rework", "blocking review comments, round " + (rounds + 1) + "/" + CAP);
            default -> waiting(item, state);
        };
    }

    /** Human-only labels on the item that no maintainer added: they do not count and are to be removed. */
    public Set<String> invalidHumanLabels(Item item) {
        var invalid = new LinkedHashSet<String>();
        for (var label : HUMAN_ONLY) {
            if (!item.labels().contains(label)) {
                continue;
            }
            // needs-triage is the entry gate: once a maintainer admitted the issue, the orchestrator may set it again.
            boolean valid = label.equals(NEEDS_TRIAGE)
                    ? item.pr() || admitted(item)
                    : lastAdded(item, label).map(e -> maintainers.contains(e.actor())).orElse(false);
            if (!valid) {
                invalid.add(label);
            }
        }
        return invalid;
    }

    private boolean admitted(Item item) {
        return item.events().stream().anyMatch(e -> e.label().equals(NEEDS_TRIAGE) && maintainers.contains(e.actor()));
    }

    private Optional<String> approvalProblem(Item item) {
        var approval = lastAdded(item, PROPOSAL_APPROVED);
        if (approval.isEmpty()) {
            return Optional.of("no label event for " + PROPOSAL_APPROVED);
        }
        var proposal = currentProposal(item);
        if (proposal.isEmpty()) {
            return Optional.of("no proposal comment");
        }
        if (!proposalIntact(proposal.get())) {
            return Optional.of("the proposal was edited after it was posted");
        }
        if (approval.get().at().isBefore(proposal.get().createdAt())) {
            return Optional.of("approved before the current proposal was posted");
        }
        return Optional.empty();
    }

    /**
     * The proposal posted by the last triage: the newest proposal comment posted after {@code sdlc:needs-triage} was
     * last added. Empty when that triage posted none, for example when its comment failed after the labels moved.
     */
    private static Optional<Comment> currentProposal(Item item) {
        var triaged = lastAdded(item, NEEDS_TRIAGE).map(LabelEvent::at).orElse(Instant.MIN);
        return item.comments().reversed().stream()
                .filter(c -> c.body().startsWith(PROPOSAL_MARKER))
                .filter(c -> !c.createdAt().isBefore(triaged))
                .findFirst();
    }

    /** Whether the proposal's first line, after the marker, names the split kind. */
    private static boolean isSplit(Comment proposal) {
        return proposal.body().lines().skip(1).findFirst().filter(l -> l.endsWith("(proposal: split)")).isPresent();
    }

    private static final Pattern ISSUE_REF = Pattern.compile("#(\\d+)");

    /** The issue numbers named in the "Depends on" section of an issue body, or on a "Depends on:" line. */
    static Set<Integer> dependencies(String body) {
        var numbers = new TreeSet<Integer>();
        boolean section = false;
        for (var line : body.lines().toList()) {
            if (line.matches("#{1,6} .*") || line.startsWith("<!--")) {
                section = line.matches("(?i)#+ +depends on\\b.*");
            }
            if (section || line.matches("(?i)depends on\\b.*")) {
                ISSUE_REF.matcher(line).results().forEach(m -> numbers.add(Integer.parseInt(m.group(1))));
            }
        }
        return numbers;
    }

    private static boolean proposalIntact(Comment comment) {
        var body = comment.body();
        int end = body.indexOf(" -->");
        int newline = body.indexOf('\n');
        return end > 0 && newline > end && body.substring(PROPOSAL_MARKER.length(), end).equals(hash(answersCleared(body.substring(newline + 1))));
    }

    // --- what a stage's output leads to

    /** The outcomes of a finished stage. out is the stage's final JSON object, null when it had none. */
    public List<Outcome> after(Item item, String stage, JsonNode out) {
        return switch (stage) {
            case "ci" -> List.of(outcome(item, item.ci() == Ci.FAILED ? CI_FAILED : IN_REVIEW, Set.of(), Set.of(), List.of()));
            case "triage" -> List.of(triage(item, out));
            case "apply-proposal" -> {
                check(out, stage, "issue", item);
                var remove = triageLabels(item);
                remove.add(PROPOSAL_APPROVED);
                if (currentProposal(item).filter(Pipeline::isSplit).isPresent()) {
                    if (out.path("issues").isEmpty()) {
                        throw new BadOutput("apply-proposal: the split created no sub-issues");
                    }
                    // The work is now in the sub-issues. Triage would only ask what to do with a body that lists them.
                    remove.add(PROPOSAL_PENDING);
                    yield List.of(new Outcome(item.number(), false, null, Set.of(), remove, List.of()));
                }
                yield List.of(outcome(item, NEEDS_TRIAGE, Set.of(), remove, List.of()));
            }
            case "implement" -> {
                check(out, stage, "issue", item);
                int pr = out.path("pr").asInt(0);
                if (pr <= 0) {
                    var blocked = out.path("blocked").asString("");
                    throw new BadOutput(blocked.isBlank() ? "implement: no pr number" : "implement: blocked: " + blocked);
                }
                yield List.of(outcome(item, IN_PROGRESS, Set.of(), Set.of(), List.of()),
                        new Outcome(pr, true, IN_PROGRESS, Set.of(), Set.of(), List.of()));
            }
            case "ci-fix", "rework" -> {
                check(out, stage, "pr", item);
                var blocked = out.path("blocked").asString("");
                if (stage.equals("ci-fix") && !blocked.isBlank()) {
                    throw new BadOutput("ci-fix: blocked: " + blocked);
                }
                yield List.of(outcome(item, IN_PROGRESS, Set.of(), Set.of(), List.of()));
            }
            case "review" -> List.of(review(item, out));
            case "followups" -> {
                check(out, stage, "pr", item);
                // Merged and done: the PR and its issue keep no state label.
                var outcomes = new ArrayList<>(cleanup(item));
                // Agents never set labels: the orchestrator marks the issues the agent filed.
                out.path("issues").forEach(n -> outcomes.add(new Outcome(n.asInt(), false, null, Set.of(AGENT_PROPOSED), Set.of(), List.of())));
                yield List.copyOf(outcomes);
            }
            case "doc-update" -> {
                check(out, stage, "pr", item);
                yield List.of();
            }
            default -> throw new IllegalArgumentException("Unknown stage: " + stage);
        };
    }

    /** Removes the state labels of a merged PR and of the issue named in its sdlc/<issue>-<slug> branch. */
    private static List<Outcome> cleanup(Item pr) {
        var outcomes = new ArrayList<Outcome>();
        var states = new LinkedHashSet<>(pr.labels());
        states.retainAll(STATES);
        if (!states.isEmpty()) {
            outcomes.add(new Outcome(pr.number(), true, null, Set.of(), states, List.of()));
        }
        var issue = ISSUE_BRANCH.matcher(pr.branch());
        if (issue.find()) {
            // The issue stays in-progress from implement until the merge; later states live on the PR.
            outcomes.add(new Outcome(Integer.parseInt(issue.group(1)), false, null, Set.of(), Set.of(IN_PROGRESS), List.of()));
        }
        return outcomes;
    }

    private static final Pattern ISSUE_BRANCH = Pattern.compile("^sdlc/(\\d+)-");

    /** Stop and hand the item to a maintainer. */
    public Outcome escalate(Item item, String why) {
        return outcome(item, NEEDS_HUMAN, Set.of(), Set.of(), List.of("@" + notify + " needs a human: " + why));
    }

    private Outcome triage(Item item, JsonNode out) {
        check(out, "triage", "issue", item);
        var verdict = out.path("verdict").asString();
        var reasons = bullets(out.path("reasons"));
        var oldVerdicts = triageLabels(item);
        if (verdict.equals("ready")) {
            return outcome(item, READY, Set.of(), oldVerdicts, List.of());
        }
        if (verdict.equals("conflicts-architecture")) {
            var verdictLabel = TRIAGE_PREFIX + verdict;
            oldVerdicts.remove(verdictLabel);
            var conflicts = StreamSupport.stream(out.path("conflicts").spliterator(), false)
                    .map(c -> "- `" + c.path("doc").asString() + "`: " + c.path("why").asString())
                    .collect(Collectors.joining("\n"));
            return outcome(item, NEEDS_HUMAN, Set.of(verdictLabel), oldVerdicts, List.of(
                    "@" + notify + " needs a human: the issue conflicts with the architecture.\n\n" + reasons + "\n\n" + conflicts));
        }
        if (!PROPOSAL_VERDICTS.contains(verdict)) {
            throw new BadOutput("triage: unknown verdict '" + verdict + "'");
        }
        var proposal = text(out.path("proposal").path("body"));
        if (proposal.isBlank()) {
            throw new BadOutput("triage: verdict " + verdict + " without a proposal");
        }
        var content = """
                **Triage: %s** (proposal: %s)

                %s

                %s

                A maintainer ticks one box per ambiguity (or writes after `Other:`), then adds `%s`. Any other edit to this comment voids the approval.
                """.formatted(verdict, out.path("proposal").path("kind").asString(), reasons, proposal, PROPOSAL_APPROVED);
        var verdictLabel = TRIAGE_PREFIX + verdict;
        oldVerdicts.remove(verdictLabel);
        return outcome(item, PROPOSAL_PENDING, Set.of(verdictLabel), oldVerdicts,
                List.of(PROPOSAL_MARKER + hash(answersCleared(content)) + " -->\n" + content));
    }

    private Outcome review(Item item, JsonNode out) {
        check(out, "review", "pr", item);
        var verdict = out.path("verdict").asString();
        if (!verdict.equals("approve") && !verdict.equals("changes")) {
            throw new BadOutput("review: unknown verdict '" + verdict + "'");
        }
        var lines = new ArrayList<String>();
        // A review that checked no criterion proves nothing.
        boolean unmet = out.path("criteria").isEmpty();
        if (unmet) {
            lines.add("- The review checked no acceptance criteria.");
        }
        for (var c : out.path("criteria")) {
            unmet |= !c.path("met").asBoolean(false);
            lines.add("- " + (c.path("met").asBoolean(false) ? "✅" : "❌") + " " + c.path("id").asString() + ": " + c.path("evidence").asString());
        }
        boolean blocking = false;
        for (var c : out.path("comments")) {
            blocking |= c.path("blocking").asBoolean(false);
            lines.add("- **" + (c.path("blocking").asBoolean(false) ? "blocking" : "non-blocking") + "** `"
                    + c.path("path").asString() + ":" + c.path("line").asString() + "`: " + c.path("body").asString());
        }
        if (!out.path("tests_first").asBoolean(false)) {
            lines.add("- Tests did not come first (commit 1 should hold the failing tests).");
        }
        if (out.path("focus").isEmpty()) {
            lines.add("- The review reported no focus points.");
        } else {
            lines.add("\n<details><summary>Focus points</summary>\n");
            out.path("focus").forEach(f -> lines.add("- " + f.path("group").asString("") + ": "
                    + f.path("status").asString("") + ", " + f.path("evidence").asString("")));
            lines.add("\n</details>");
        }
        // The rule, not the agent, decides: an approval with blocking comments or unmet criteria is a change request.
        boolean approve = verdict.equals("approve") && !blocking && !unmet;
        var body = "**Agent review: " + (approve ? "approve" : "changes") + "**\n\n" + String.join("\n", lines);
        return approve
                ? outcome(item, REVIEW_APPROVED, Set.of(), Set.of(), List.of("@" + notify + " ready for your review.\n\n" + body))
                : outcome(item, CHANGES_REQUESTED, Set.of(), Set.of(), List.of(body));
    }

    static final String REVIEW_RULES = ".sdlc/code-review-rules.md";

    /** Refuses a review approval when the agent did not read the review rules in full. */
    static void checkRulesRead(List<Outcome> outcomes, boolean rulesRead) {
        if (!rulesRead && outcomes.stream().anyMatch(o -> REVIEW_APPROVED.equals(o.state()))) {
            throw new BadOutput("approved without reading " + REVIEW_RULES + " in full");
        }
    }

    // --- helpers

    private static Outcome outcome(Item item, String state, Set<String> add, Set<String> remove, List<String> comments) {
        var removeAll = new LinkedHashSet<>(remove);
        item.labels().stream().filter(STATES::contains).filter(l -> !l.equals(state)).forEach(removeAll::add);
        removeAll.retainAll(item.labels());
        return new Outcome(item.number(), item.pr(), state, Set.copyOf(add), removeAll, List.copyOf(comments));
    }

    private static void check(JsonNode out, String stage, String key, Item item) {
        if (out == null || !out.isObject()) {
            throw new BadOutput(stage + ": no JSON object at the end of the output");
        }
        if (!out.path("stage").asString().equals(stage)) {
            throw new BadOutput(stage + ": output is for stage '" + out.path("stage").asString() + "'");
        }
        if (out.path(key).asInt(-1) != item.number()) {
            throw new BadOutput(stage + ": output is for " + key + " " + out.path(key).asString() + ", not " + item.number());
        }
    }

    private static Set<String> triageLabels(Item item) {
        return item.labels().stream().filter(l -> l.startsWith(TRIAGE_PREFIX)).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Optional<String> state(Set<String> labels) {
        return STATES.stream().filter(labels::contains).findFirst();
    }

    private static Optional<LabelEvent> lastAdded(Item item, String label) {
        return item.events().reversed().stream().filter(e -> e.label().equals(label)).findFirst();
    }

    private static Decision waiting(Item item, String reason) {
        return new Decision(item, null, reason);
    }

    private static String bullets(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(r -> "- " + r.asString()).collect(Collectors.joining("\n"));
    }

    /** A proposal body is text, or one entry per sub-issue. */
    private static String text(JsonNode node) {
        if (node.isArray()) {
            return StreamSupport.stream(node.spliterator(), false)
                    .map(n -> n.isString() ? n.asString() : n.toPrettyString())
                    .collect(Collectors.joining("\n\n---\n\n"));
        }
        return node.isString() ? node.asString() : node.isMissingNode() || node.isNull() ? "" : node.toPrettyString();
    }

    private static final Pattern TASK = Pattern.compile("(?m)^(\\s*[-*] )\\[[ xX]\\] (?:(Other:).*|(.*))$");

    /** The proposal as triage posted it: boxes unticked, text written after "Other:" dropped, LF line endings. */
    static String answersCleared(String content) {
        // GitHub can store a comment edited in the web UI with CRLF line endings.
        return TASK.matcher(content.replace("\r\n", "\n")).replaceAll(m -> Matcher.quoteReplacement(
                m.group(1) + "[ ] " + (m.group(2) != null ? "Other:" : m.group(3))));
    }

    static String hash(String content) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static Map<String, Integer> counters(Item item) {
        return item.comments().stream().filter(c -> c.body().startsWith(COUNTERS_MARKER)).findFirst()
                .map(c -> counters(c.body())).orElse(Map.of());
    }

    static Map<String, Integer> counters(String body) {
        var counters = new TreeMap<String, Integer>();
        // Only the marker counts: the visible line after it is for people and may name the same keys.
        var hidden = body.substring(COUNTERS_MARKER.length());
        int end = hidden.indexOf("-->");
        for (var token : (end < 0 ? hidden : hidden.substring(0, end)).trim().split("\\s+")) {
            var kv = token.split("=", 2);
            if (kv.length == 2 && kv[1].matches("\\d+")) {
                counters.put(kv[0], Integer.parseInt(kv[1]));
            }
        }
        return counters;
    }

    /**
     * The hidden marker the orchestrator reads, then one visible line: a comment holding only the marker renders as
     * "No description provided." on GitHub.
     */
    static String countersBody(Map<String, Integer> counters) {
        var sorted = new TreeMap<>(counters);
        var hidden = sorted.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(" "));
        var visible = sorted.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue() + (CAPPED.contains(e.getKey()) ? "/" + CAP : ""))
                .collect(Collectors.joining(", "));
        return COUNTERS_MARKER + " " + hidden + " -->\n_sdlc bookkeeping, edited by the orchestrator: " + visible + "._";
    }

    /** The counted stages that escalate once they reach CAP. */
    private static final Set<String> CAPPED = Set.of("ci-fix", "rework");

    /** Changed lines outside tests, docs and generated code. */
    static int functionalLines(Map<String, Integer> changesByFile) {
        // shortcut: path heuristics, not the build's real source sets; tighten if PRs slip through.
        return changesByFile.entrySet().stream()
                .filter(e -> {
                    var p = "/" + e.getKey();
                    return !p.contains("/src/test/") && !p.endsWith(".md") && !p.endsWith(".adoc")
                            && !p.contains("/wiki/") && !p.contains("/docs/")
                            && !p.contains("/target/") && !p.contains("/generated");
                })
                .mapToInt(Map.Entry::getValue).sum();
    }

    static Ci ci(JsonNode rollup) {
        boolean pending = rollup.isEmpty();
        for (var check : rollup) {
            // CheckRun has status + conclusion; StatusContext has state.
            var result = check.has("state") ? check.path("state").asString() : check.path("conclusion").asString();
            switch (result) {
                case "FAILURE", "ERROR", "CANCELLED", "TIMED_OUT", "ACTION_REQUIRED", "STARTUP_FAILURE" -> {
                    return Ci.FAILED;
                }
                case "SUCCESS", "NEUTRAL", "SKIPPED" -> {
                }
                default -> pending = true;
            }
        }
        return pending ? Ci.PENDING : Ci.PASSED;
    }
}
