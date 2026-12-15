package org.acme.api.pricing;

import java.math.BigDecimal;

import org.acme.api.claims.IncidentType;

/**
 * What the approved claims of one incident type cost Acme in one region over a period.
 *
 * @param region the ISO 3166-2 code of the region
 * @param incidentType the kind of incident
 * @param losses the number of losses
 * @param total the sum of the losses, in euros
 */
public record ExposureResponse(String region, IncidentType incidentType, long losses, BigDecimal total) {
}
