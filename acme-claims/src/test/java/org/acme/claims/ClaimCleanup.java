package org.acme.claims;

/**
 * Test helper that removes every claim without a version check. Test helper.
 */
public final class ClaimCleanup {

    private ClaimCleanup() {
    }

    /**
     * Deletes all claims in one bulk statement. The background payment of an approved claim may change a claim at any
     * time, so a delete that checks the version would fail at random.
     */
    public static void deleteAll() {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
