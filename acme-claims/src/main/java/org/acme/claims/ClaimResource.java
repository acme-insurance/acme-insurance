package org.acme.claims;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecidedClaimsSummaryResponse;
import org.acme.api.claims.DecisionRequest;
import org.acme.api.claims.IbanCorrectionRequest;
import org.acme.api.claims.IncidentType;
import org.acme.claims.payments.IbanCorrectionService;
import org.acme.api.claims.PaymentResponse;
import org.jboss.resteasy.reactive.RestResponse;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Path("/claims")
@RunOnVirtualThread
public class ClaimResource {

    private final ClaimService claims;

    private final IbanCorrectionService ibanCorrections;

    private final ClaimAccess access;

    public ClaimResource(ClaimService claims, IbanCorrectionService ibanCorrections, ClaimAccess access) {
        this.access = access;
        this.claims = claims;
        this.ibanCorrections = ibanCorrections;
    }

    @POST
    @RolesAllowed("customer")
    public RestResponse<ClaimResponse> register(@Valid @NotNull ClaimRegistrationRequest request) {
        if (!access.canSee(request.policyNumber())) {
            throw new ForbiddenException();
        }
        ClaimResponse created = claims.register(request);
        URI location = UriBuilder.fromResource(ClaimResource.class).path("{id}").build(created.id());
        return RestResponse.ResponseBuilder.<ClaimResponse>created(location).entity(created).build();
    }

    /**
     * Lists claims, newest registration first.
     *
     * @param page the page number, starting at 0; a number that is not a non-negative integer gives a 400.
     *             The parameter is a string because a failed conversion of an {@code int} would give a 404
     * @param status the status to keep, or absent for every status; an unknown name gives a 400
     * @return the claims of the page, empty when there are none
     */
    @GET
    @RolesAllowed({ "customer", "adjuster", "regulator" })
    public List<ClaimResponse> list(@QueryParam("page") @DefaultValue("0") @Pattern(regexp = "\\d{1,9}") String page,
            @QueryParam("status") String status) {
        ClaimStatus wanted = null;
        if (status != null && !status.isEmpty()) {
            try {
                wanted = ClaimStatus.valueOf(status);
            } catch (IllegalArgumentException e) {
                throw new BadRequestException(Response.status(Response.Status.BAD_REQUEST)
                        .type(MediaType.TEXT_PLAIN)
                        .entity("Unknown status. Valid statuses: "
                                + Arrays.stream(ClaimStatus.values()).map(Enum::name).collect(Collectors.joining(", ")))
                        .build(), e);
            }
        }
        int pageNumber = Integer.parseInt(page);
        ClaimStatus kept = wanted;
        Optional<List<String>> own = access.ownPolicies();
        if (own.isPresent()) {
            return claims.listOf(own.get(), kept, pageNumber);
        }
        return claims.list(kept, pageNumber);
    }

    /**
     * Summarizes the decided claims of one garage, for a regulator who asks why they were paid.
     *
     * @param garage the garage name, required, at most 200 characters; compared after trimming and ignoring case
     * @param incidentType the incident type to keep, or absent for every type; an unknown name gives a 400
     * @param from the first decision date to keep (ISO date), or absent; a bad date gives a 400
     * @param to the last decision date to keep, included (ISO date), or absent; a bad date gives a 400
     * @param page the page number of the claim ids, starting at 0
     * @return the summary
     */
    @GET
    @Path("decided")
    @RolesAllowed("regulator")
    public DecidedClaimsSummaryResponse decided(@QueryParam("garage") @NotBlank @Size(max = 200) String garage,
            @QueryParam("incidentType") String incidentType, @QueryParam("from") String from,
            @QueryParam("to") String to,
            @QueryParam("page") @DefaultValue("0") @Pattern(regexp = "\\d{1,9}") String page) {
        IncidentType type = null;
        if (incidentType != null && !incidentType.isEmpty()) {
            try {
                type = IncidentType.valueOf(incidentType);
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Unknown incident type", e);
            }
        }
        return claims.summarizeDecided(garage, type, DateParameter.parse(from), DateParameter.parse(to), Integer.parseInt(page));
    }

    @GET
    @Path("{id}")
    @RolesAllowed({ "customer", "adjuster", "regulator" })
    public ClaimResponse get(@PathParam("id") UUID id) {
        return visible(id);
    }

    private ClaimResponse visible(UUID id) {
        ClaimResponse claim = claims.find(id).orElseThrow(NotFoundException::new);
        if (!access.canSee(claim.policyNumber())) {
            throw new NotFoundException();
        }
        return claim;
    }

    /**
     * Stores the adjuster's decision. An approval carries an amount, a rejection does not.
     *
     * @param id the claim id
     * @param request the decision
     * @return the decided claim
     */
    @POST
    @Path("{id}/decision")
    @RolesAllowed("adjuster")
    public ClaimResponse decide(@PathParam("id") UUID id, @Valid @NotNull DecisionRequest request) {
        return claims.decide(id, request);
    }

    /**
     * Reads the audit trail of a claim.
     *
     * @param id the claim id
     * @return the entries in the order they were recorded, empty when the claim is not assessed yet
     */
    @GET
    @Path("{id}/audit")
    @RolesAllowed({ "adjuster", "regulator" })
    public List<AuditEntryResponse> audit(@PathParam("id") UUID id) {
        return claims.auditTrail(id);
    }

    /**
     * Reads the payments of a claim.
     *
     * @param id the claim id
     * @return the payments, empty when the claim is not paid
     */
    @GET
    @Path("{id}/payments")
    @RolesAllowed({ "customer", "adjuster", "regulator" })
    public List<PaymentResponse> payments(@PathParam("id") UUID id) {
        visible(id);
        return claims.paymentsOf(id);
    }

    /**
     * Takes the corrected IBAN of a claim whose payment the bank rejected. The payment is made again after the
     * response: read the claim or its payments for the result.
     *
     * @param id the claim id
     * @param request the corrected IBAN
     * @return the claim, reopened for its payment
     */
    @POST
    @Path("{id}/payment/iban")
    @RolesAllowed("customer")
    public RestResponse<ClaimResponse> correctIban(@PathParam("id") UUID id,
            @Valid @NotNull IbanCorrectionRequest request) {
        visible(id);
        return switch (ibanCorrections.correct(id, request.iban())) {
            case ACCEPTED -> RestResponse.ResponseBuilder
                    .<ClaimResponse>create(RestResponse.Status.ACCEPTED, claims.find(id).orElseThrow(NotFoundException::new))
                    .build();
            case INVALID_IBAN -> throw new BadRequestException("The IBAN is not valid");
            case UNKNOWN_CLAIM -> throw new NotFoundException();
            case NOT_REJECTED -> throw new ClientErrorException("The payment of the claim is not rejected",
                    Response.Status.CONFLICT);
        };
    }
}
