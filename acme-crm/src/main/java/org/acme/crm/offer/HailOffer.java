package org.acme.crm.offer;

/**
 * An offer written after a hail claim, with the reason for it.
 *
 * @param text the offer, as the customer reads it
 * @param rationale why the offer is made this way
 */
public record HailOffer(String text, String rationale) {
}
