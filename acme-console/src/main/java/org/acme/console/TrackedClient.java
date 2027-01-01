package org.acme.console;

/**
 * A client and the number of calls running on it. Once retired, the client is closed when its last call has ended, or
 * at once when no call is running.
 *
 * @param <T> the client type
 */
final class TrackedClient<T> {

    private final T client;
    private final Runnable closeAction;
    private int running;
    private boolean retired;
    private boolean closed;

    TrackedClient(T client, Runnable closeAction) {
        this.client = client;
        this.closeAction = closeAction;
    }

    T client() {
        return client;
    }

    /**
     * Registers a call. Returns false when the client is retired: the caller must take the current client instead.
     */
    synchronized boolean acquire() {
        if (retired) {
            return false;
        }
        running++;
        return true;
    }

    /**
     * Ends a call registered with {@link #acquire()}.
     */
    void release() {
        boolean close;
        synchronized (this) {
            running--;
            close = shouldClose();
        }
        if (close) {
            closeAction.run();
        }
    }

    /**
     * Marks the client as replaced. It accepts no new call and is closed once the running calls have ended.
     */
    void retire() {
        boolean close;
        synchronized (this) {
            retired = true;
            close = shouldClose();
        }
        if (close) {
            closeAction.run();
        }
    }

    private boolean shouldClose() {
        if (retired && running == 0 && !closed) {
            closed = true;
            return true;
        }
        return false;
    }
}
