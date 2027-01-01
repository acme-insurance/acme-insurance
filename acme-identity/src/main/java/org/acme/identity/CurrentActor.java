package org.acme.identity;

import java.util.Optional;

/**
 * Tells who a request is for. Application code asks this interface, never the security identity.
 */
public interface CurrentActor {

    /**
     * The person the current request is for.
     *
     * @return the user name, or empty when security is off or nobody is signed in
     */
    Optional<String> person();

    /**
     * The application that runs the code.
     *
     * @return the value of {@code quarkus.application.name}
     */
    String workload();

    /**
     * Runs a task for a given person, on the current thread and on the threads the task forks with structured
     * concurrency. Inside the task, {@link #person()} returns that person. Use it where no request is running, for
     * example an assessment started by a job.
     *
     * @param person the person, or {@code null} to leave {@link #person()} as it is
     * @param task the task
     * @param <T> the type of the result
     * @return the result of the task
     */
    <T> T runFor(String person, java.util.function.Supplier<T> task);

    /**
     * Runs a task for a given person, see {@link #runFor(String, java.util.function.Supplier)}.
     *
     * @param person the person, or {@code null} to leave {@link #person()} as it is
     * @param task the task
     */
    default void runFor(String person, Runnable task) {
        runFor(person, () -> {
            task.run();
            return null;
        });
    }
}
