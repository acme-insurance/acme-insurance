package org.acme.claims.llm;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;

/**
 * Runs a model call on the virtual-thread executor and bounds it with the configured LLM timeout. It is a plain helper
 * owned by each agent, not a CDI bean.
 */
public final class LlmCalls {

    private final LlmConfig config;
    private final ExecutorService executor;

    /**
     * Creates the helper.
     *
     * @param config LLM configuration, including the timeout
     * @param executor the Quarkus virtual-thread executor running the calls
     */
    public LlmCalls(LlmConfig config, ExecutorService executor) {
        this.config = config;
        this.executor = executor;
    }

    /**
     * Runs the call and waits for its result. On timeout or interrupt the call is cancelled. Every failure is wrapped
     * with the given factory.
     *
     * @param call the model call
     * @param failure creates the exception to throw from a message and a cause
     * @param <T> the result type
     * @param <E> the exception type thrown on failure
     * @return the result of the call
     * @throws E when the call times out, fails or is interrupted
     */
    public <T, E extends RuntimeException> T call(Callable<T> call, BiFunction<String, Throwable, E> failure) {
        Future<T> future = executor.submit(call);
        try {
            return future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw failure.apply("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw failure.apply("The model call failed or its answer cannot be mapped", e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw failure.apply("Interrupted while waiting for the model", e);
        }
    }
}
