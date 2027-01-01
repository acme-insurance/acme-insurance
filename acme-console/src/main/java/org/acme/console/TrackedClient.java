package org.acme.console;

/**
 * A client and the number of calls running on it. Once retired, the client is closed when its last call has ended, or
 * at once when no call is running.
 *
 * @param <T> the client type
 */
final class TrackedClient<T> {

    TrackedClient(T client, Runnable closeAction) {
        throw new UnsupportedOperationException();
    }

    T client() {
        throw new UnsupportedOperationException();
    }

    /**
     * Registers a call. Returns false when the client is retired: the caller must take the current client instead.
     */
    boolean acquire() {
        throw new UnsupportedOperationException();
    }

    /**
     * Ends a call registered with {@link #acquire()}.
     */
    void release() {
        throw new UnsupportedOperationException();
    }

    /**
     * Marks the client as replaced. It accepts no new call and is closed once the running calls have ended.
     */
    void retire() {
        throw new UnsupportedOperationException();
    }
}
