package org.acme.promptversion;

/**
 * Computes the version of the prompt an AI Service interface runs with. The version changes whenever a system or
 * user message template of the interface changes.
 */
public interface PromptVersions {

    /**
     * Computes the prompt version of an AI Service interface from its {@code @SystemMessage} and
     * {@code @UserMessage} annotations.
     *
     * @param agent the AI Service interface, not null
     * @return the version, a hex hash that is never blank
     * @throws NullPointerException when the interface is null
     */
    String of(Class<?> agent);
}
