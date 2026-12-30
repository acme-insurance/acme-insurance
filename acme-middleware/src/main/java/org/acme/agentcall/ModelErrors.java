package org.acme.agentcall;

/**
 * Rules to tell a transient model error from a final one.
 */
public final class ModelErrors {

    private ModelErrors() {
    }

    /**
     * Tells whether a failed agent call failed for a transient reason: a rate limit, a server error or a connection
     * failure of the model, found in the cause chain. A timeout or an invalid answer anywhere in the cause chain
     * makes the error final, even when a transient cause is also there.
     *
     * @param failure the exception caught around the agent call
     * @return {@code true} when the call is worth trying again later
     */
    public static boolean isTransient(Throwable failure) {
        throw new UnsupportedOperationException("not implemented");
    }
}
