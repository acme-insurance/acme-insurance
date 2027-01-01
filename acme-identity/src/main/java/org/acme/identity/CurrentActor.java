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
}
