package org.acme.crm.offer;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.acme.audit.AuditLog;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;

/**
 * Lists proposed offers and stores the decision of a sales rep with an audit entry, in one transaction.
 */
@ApplicationScoped
public class OfferDecider {

    private static final String ACTION = "offer-decision";

    private record Details(long offerId, OfferDecisionOutcome outcome, String reason) {
    }

    private final OfferConfig config;
    private final AuditLog auditLog;
    private final ObjectMapper mapper;

    public OfferDecider(OfferConfig config, AuditLog auditLog, ObjectMapper mapper) {
        this.config = config;
        this.auditLog = auditLog;
        this.mapper = mapper;
    }

    /**
     * Lists the oldest offers with a status, at most one page.
     *
     * @param status the status
     * @return the offers, empty if there is none
     */
    @Transactional
    public List<OfferResponse> list(HailOfferStatus status) {
        return HailOfferEntity.listByStatus(status, config.pageSize()).stream().map(OfferDecider::toResponse)
                .toList();
    }

    /**
     * Decides a proposed offer. The offer row is locked, so two decisions at once cannot both succeed.
     *
     * @param id the offer id
     * @param request the decision
     * @return the decided offer
     * @throws NotFoundException when there is no such offer
     * @throws ClientErrorException with status 409 when the offer is not proposed: already decided, or deferred
     */
    @Transactional
    public OfferResponse decide(long id, OfferDecisionRequest request) {
        HailOfferEntity offer = HailOfferEntity.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (offer == null) {
            throw new NotFoundException();
        }
        if (offer.status != HailOfferStatus.PROPOSED) {
            String message = offer.status == HailOfferStatus.DEFERRED ? "The offer is not proposed yet"
                    : "The offer is already decided";
            throw new ClientErrorException(Response.status(Response.Status.CONFLICT).type(MediaType.TEXT_PLAIN)
                    .entity(message).build());
        }
        offer.status = request.outcome().toStatus();
        offer.decidedBy = request.salesRep();
        offer.decisionReason = request.reason();
        offer.decidedAt = Instant.now();
        auditLog.record(offer.claimId.toString(), request.salesRep(), ACTION,
                mapper.writeValueAsString(new Details(id, request.outcome(), request.reason())));
        return toResponse(offer);
    }

    private static OfferResponse toResponse(HailOfferEntity offer) {
        return new OfferResponse(offer.id, offer.claimId, offer.customerId, offer.text, offer.rationale,
                offer.status, offer.createdAt);
    }
}
