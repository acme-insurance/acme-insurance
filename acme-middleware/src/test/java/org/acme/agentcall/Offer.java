package org.acme.agentcall;

import jakarta.validation.constraints.NotBlank;

/**
 * Answer of the test agent.
 */
public record Offer(@NotBlank String text, int price) {
}
