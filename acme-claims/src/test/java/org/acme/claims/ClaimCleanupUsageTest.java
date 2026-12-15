package org.acme.claims;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The test classes of Claims clean the claims with the shared helper, not one by one.
 */
class ClaimCleanupUsageTest {

    private static final Path TESTS = Path.of("src/test/java/org/acme/claims");

    private static final List<String> CLEANING_CLASSES = List.of(
            "ClaimDecisionTest", "ClaimConcurrentDecisionTest", "ClaimReserveTest", "AutoApprovalTest",
            "MarieHailClaimEndToEndTest", "AdjusterQueueTest", "AdjusterQueuePagingTest",
            "AdjusterQueueMissingStepsTest", "AdjusterQueueMissingProposalTest",
            "AdjusterQueueMissingProposalWarningTest");

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(TESTS)) {
            return files.filter(f -> f.toString().endsWith(".java")).toList();
        }
    }

    @Test
    void ac2NoTestDeletesTheClaimsOneByOne() throws IOException {
        for (Path file : sources()) {
            if (file.getFileName().toString().equals("ClaimCleanupUsageTest.java")) {
                continue;
            }
            assertThat(Files.readString(file)).as(file.toString()).doesNotContain("ClaimEntity::delete");
        }
    }

    @Test
    void ac2EveryCleaningClassUsesTheSharedHelper() throws IOException {
        List<Path> files = sources();
        for (String name : CLEANING_CLASSES) {
            Path file = files.stream().filter(f -> f.getFileName().toString().equals(name + ".java")).findFirst()
                    .orElseThrow();
            assertThat(Files.readString(file)).as(name).contains("ClaimCleanup.deleteAll()");
        }
    }
}
