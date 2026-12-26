package org.acme.claims.policy;

/**
 * Where {@link PolicyService} reads its facts from.
 */
public enum PolicySource {

    /**
     * The in-process fake loaded from sample files.
     */
    FAKE,

    /**
     * The read tables kept up to date from the Policy topics (ADR 0013).
     */
    VIEW
}
