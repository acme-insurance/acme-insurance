package org.acme.sdlc;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * An issue or pull request, as GitHub reports it. For an issue, branch is empty, ci is PENDING and functionalLines is 0.
 * openDependencies holds the issues under "Depends on" that are not done yet; it is filled only for a ready issue.
 */
public record Item(int number, boolean pr, boolean open, boolean merged, String title, String branch,
                   Set<String> labels, List<LabelEvent> events, List<Comment> comments, Ci ci, int functionalLines,
                   Set<Integer> openDependencies) {

    public record LabelEvent(String label, String actor, Instant at) {
    }

    public record Comment(long id, String author, String body, Instant createdAt) {
    }

    public enum Ci {PENDING, PASSED, FAILED}
}
