package org.acme.claims;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Persistent claim. Never exposed by the REST API: see {@code ClaimResponse}.
 */
@Entity
@Table(name = "claim")
public class ClaimEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @Column(nullable = false, length = 50)
    public String policyNumber;

    @Column(nullable = false)
    public LocalDate incidentDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public IncidentType incidentType;

    @Column(nullable = false, length = 2000)
    public String description;

    @ElementCollection
    @CollectionTable(name = "claim_document", joinColumns = @JoinColumn(name = "claim_id"))
    @Column(name = "document_id", nullable = false, length = 100)
    public List<String> documentIds = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public ClaimStatus status;

    /**
     * The proposal of the assessment as JSON, {@code null} until the claim is proposed.
     */
    @Column(length = 20000)
    public String proposalJson;

    /**
     * Why the claim goes to an adjuster, in the order of the routing rules. Empty for an automatic decision.
     */
    @ElementCollection
    @CollectionTable(name = "claim_routing_reason", joinColumns = @JoinColumn(name = "claim_id"))
    @OrderColumn(name = "position")
    @Column(name = "reason", nullable = false, length = 200)
    public List<String> routingReasons = new ArrayList<>();

    @Column(length = 100)
    public String failureStep;

    @Column(length = 1000)
    public String failureReason;

    /**
     * Counts the claims on the given policies, without one claim.
     *
     * @param excludedId the claim to leave out
     * @param policyNumbers the policy numbers to look at
     * @return the number of other claims
     */
    public static int countOthersOnPolicies(UUID excludedId, List<String> policyNumbers) {
        if (policyNumbers.isEmpty()) {
            return 0;
        }
        return (int) count("policyNumber in ?1 and id <> ?2", policyNumbers, excludedId);
    }

    /**
     * Lists the claims that wait for an adjuster, in no particular order.
     *
     * @return the claims, empty when there are none
     */
    public static List<ClaimEntity> awaitingAdjuster() {
        return list("status", ClaimStatus.AWAITING_ADJUSTER);
    }
}
