package org.acme.claims;

import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecidedClaimsSummaryResponse;
import org.acme.api.claims.DecisionRequest;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Registers claims and reads them back.
 */
public interface ClaimService {

    ClaimResponse register(ClaimRegistrationRequest request);

    Optional<ClaimResponse> find(UUID id);

    /**
     * Lists one page of claims, newest registration first, ties by id.
     *
     * @param status the status to keep, or {@code null} for every status
     * @param page the page number, starting at 0
     * @return the claims of the page, empty when there are none
     */
    List<ClaimResponse> list(ClaimStatus status, int page);

    /**
     * Lists one page of the claims on some policies, newest registration first, ties by id.
     *
     * @param policyNumbers the policy numbers to keep
     * @param status the status to keep, or {@code null} for every status
     * @param page the page number, starting at 0
     * @return the claims of the page, empty when there are none
     */
    List<ClaimResponse> listOf(List<String> policyNumbers, ClaimStatus status, int page);

    /**
     * Stores the adjuster's approval or rejection of a claim that awaits an adjuster.
     *
     * @param id the claim id
     * @param request the decision
     * @return the decided claim
     * @throws jakarta.ws.rs.NotFoundException when the claim does not exist
     * @throws jakarta.ws.rs.ClientErrorException with status 409 when the claim does not await an adjuster, or
     *         when an approval finds no estimate in the proposal
     * @throws jakarta.ws.rs.BadRequestException when an approved amount is above the estimate total
     */
    ClaimResponse decide(UUID id, DecisionRequest request);

    /**
     * Lists one page of the claims that wait for an adjuster, oldest registration first, ties by id.
     *
     * @param page the page number, starting at 0
     * @return the claims of the page, empty when there are none
     */
    List<AdjusterClaimResponse> awaitingAdjuster(int page);

    /**
     * Lists the audit entries of a claim in the order they were recorded.
     *
     * @param id the claim id
     * @return the entries, empty when the claim is not assessed yet
     * @throws jakarta.ws.rs.NotFoundException when the claim does not exist
     */
    List<AuditEntryResponse> auditTrail(UUID id);

    /**
     * Lists the payments recorded for a claim.
     *
     * @param id the claim id
     * @return the payments, empty when the claim is not paid
     * @throws jakarta.ws.rs.NotFoundException when the claim does not exist
     */
    List<PaymentResponse> paymentsOf(UUID id);

    /**
     * Summarizes the decided claims of one garage. The counts and totals cover every matching claim.
     *
     * @param garage the garage name, compared after trimming and ignoring case
     * @param incidentType the incident type to keep, or {@code null} for every type
     * @param from the first decision date to keep, or {@code null}
     * @param to the last decision date to keep, included, or {@code null}
     * @param page the page number of the claim ids, starting at 0
     * @return the summary
     */
    DecidedClaimsSummaryResponse summarizeDecided(String garage, IncidentType incidentType, LocalDate from,
            LocalDate to, int page);
}
