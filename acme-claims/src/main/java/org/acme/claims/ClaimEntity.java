package org.acme.claims;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.panache.common.Sort;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.LockModeType;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.ColumnDefault;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.FraudLevel;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;

/**
 * Persistent claim. Never exposed by the REST API: see {@code ClaimResponse}.
 */
@Entity
@Table(name = "claim", indexes = @Index(name = "claim_status_idx", columnList = "status"))
public class ClaimEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    /**
     * Optimistic lock: a write fails when someone else changed the claim since it was read.
     */
    @Version
    public long version;

    @Column(nullable = false, length = 50)
    public String policyNumber;

    /**
     * When the claim was registered. Orders the claims of a customer.
     */
    @Column(nullable = false)
    public Instant registeredAt;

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
     * The {@code traceparent} of the span that stored the proposal, {@code null} when there was none. A decision links
     * to it (ADR 0016).
     */
    @Column(length = 55)
    public String proposalTraceparent;

    /**
     * The signed-in person who filed the claim, null when security is off. The assessment runs for this person
     * (ADR 0019).
     */
    @Column(length = 200)
    public String registeredBy;

    /**
     * Why the claim goes to an adjuster, in the order of the routing rules. Empty for an automatic decision.
     */
    @ElementCollection
    @CollectionTable(name = "claim_routing_reason", joinColumns = @JoinColumn(name = "claim_id"))
    @OrderColumn(name = "position")
    @Column(name = "reason", nullable = false, length = 200)
    public List<String> routingReasons = new ArrayList<>();

    /**
     * When the assessment started, {@code null} until the claim is {@code ASSESSING}. Lets the recovery job find
     * an assessment that never finished.
     */
    public Instant assessingSince;

    /**
     * How many assessments of the claim have started.
     */
    @ColumnDefault("0")
    public int assessmentAttempts;

    /**
     * When the recovery job may assess the claim again after a transient failure, {@code null} when no retry waits.
     */
    public Instant nextAttemptAt;

    @Column(length = 100)
    public String failureStep;

    @Column(length = 1000)
    public String failureReason;

    /**
     * The garage of the estimate, set when the claim is proposed.
     */
    @Column(length = 200)
    public String garageName;

    /**
     * The fraud level of the proposal, {@code null} until the claim is proposed.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    public FraudLevel fraudLevel;

    /**
     * The outcome of the adjuster's decision, {@code null} until the claim is decided.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    public ClaimOutcome decisionOutcome;

    /**
     * The decided amount in euros, {@code null} until the claim is decided and for a rejection.
     */
    @Column(precision = 12, scale = 2)
    public BigDecimal decisionAmount;

    /**
     * The name of the adjuster who decided the claim, {@code null} until the claim is decided. It is personal
     * data and must not be logged.
     */
    @Column(length = 200)
    public String decisionAdjuster;

    /**
     * Why the adjuster decided as they did, {@code null} until the claim is decided.
     */
    @Column(length = 2000)
    public String decisionRationale;

    /**
     * When the decision was stored, {@code null} until the claim is decided.
     */
    public Instant decidedAt;

    /**
     * The money set aside for the claim, in euros, {@code null} until the claim is proposed.
     */
    @Column(precision = 12, scale = 2)
    public BigDecimal reserveAmount;

    /**
     * Counts the claims at the same garage as the given name that were registered before one claim and scored
     * {@code MEDIUM} or {@code HIGH}. Garage names are equal ignoring case and surrounding spaces. Claims
     * registered at the same instant are ordered by the database order of their id, so exactly one of two tied
     * claims counts the other.
     *
     * @param claimId the claim to compare with
     * @param garageName the garage name extracted from the estimate
     * @return the number of earlier suspicious claims
     * @throws IllegalArgumentException when no claim has the given id
     */
    public static int countSuspiciousAtGarage(UUID claimId, String garageName) {
        ClaimEntity claim = findById(claimId);
        if (claim == null) {
            throw new IllegalArgumentException("No claim with id " + claimId);
        }
        if (garageName == null) {
            return 0;
        }
        return (int) count("lower(trim(garageName)) = ?1 and fraudLevel in ?2 "
                + "and (registeredAt < ?3 or (registeredAt = ?3 and id < ?4))",
                garageName.strip().toLowerCase(Locale.ROOT), List.of(FraudLevel.MEDIUM, FraudLevel.HIGH),
                claim.registeredAt, claim.id);
    }

    /**
     * Counts the claims on the given policies that were registered before one claim. Claims registered at the
     * same instant are ordered by the database order of their id, so exactly one of two tied claims counts the
     * other.
     *
     * @param claimId the claim to compare with
     * @param policyNumbers the policy numbers to look at
     * @return the number of earlier claims
     * @throws IllegalArgumentException when no claim has the given id
     */
    public static int countEarlierOnPolicies(UUID claimId, List<String> policyNumbers) {
        ClaimEntity claim = findById(claimId);
        if (claim == null) {
            throw new IllegalArgumentException("No claim with id " + claimId);
        }
        if (policyNumbers.isEmpty()) {
            return 0;
        }
        return (int) count("policyNumber in ?1 and (registeredAt < ?2 or (registeredAt = ?2 and id < ?3))",
                policyNumbers, claim.registeredAt, claim.id);
    }

    /**
     * Lists one page of the claims an adjuster can pick up, oldest registration first, ties by id: the claims that
     * wait for an adjuster and have a stored proposal, and the claims whose assessment failed. Claims that wait for
     * an adjuster without a proposal are left out in the query, so a page is full when more claims follow.
     *
     * @param page the page number, starting at 0
     * @param size the number of claims on a page
     * @return the claims of the page, empty when there are none
     */
    public static List<ClaimEntity> awaitingAdjuster(int page, int size) {
        if ((long) page * size > Integer.MAX_VALUE) {
            return List.of();
        }
        return find("(status = ?1 and proposalJson is not null) or status = ?2", Sort.by("registeredAt").and("id"),
                ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.ASSESSMENT_FAILED)
                .page(page, size).list();
    }

    /**
     * Lists one page of claims, newest registration first, ties by id.
     *
     * @param status the status to keep, or {@code null} for every status
     * @param page the page number, starting at 0
     * @param size the number of claims on a page
     * @return the claims of the page, empty when there are none
     */
    public static List<ClaimEntity> newestFirst(ClaimStatus status, int page, int size) {
        if ((long) page * size > Integer.MAX_VALUE) {
            return List.of();
        }
        Sort sort = Sort.by("registeredAt", Sort.Direction.Descending).and("id");
        if (status == null) {
            return findAll(sort).page(page, size).list();
        }
        return find("status", sort, status).page(page, size).list();
    }

    /**
     * Lists one page of the claims on some policies, newest registration first, ties by id.
     *
     * @param policyNumbers the policy numbers to keep
     * @param status the status to keep, or {@code null} for every status
     * @param page the page number, starting at 0
     * @param size the number of claims on a page
     * @return the claims of the page, empty when there are none
     */
    public static List<ClaimEntity> newestFirstOnPolicies(List<String> policyNumbers, ClaimStatus status, int page,
            int size) {
        if ((long) page * size > Integer.MAX_VALUE) {
            return List.of();
        }
        Sort sort = Sort.by("registeredAt", Sort.Direction.Descending).and("id");
        if (status == null) {
            return find("policyNumber in ?1", sort, policyNumbers).page(page, size).list();
        }
        return find("policyNumber in ?1 and status = ?2", sort, policyNumbers, status).page(page, size).list();
    }

    /**
     * Lists the ids of the claims that wait for an adjuster and have no stored proposal, oldest registration first,
     * ties by id. They are left out of the adjuster queue.
     *
     * @return the ids, empty when there are none
     */
    public static List<UUID> awaitingAdjusterWithoutProposal() {
        return getEntityManager().createQuery(
                "select c.id from ClaimEntity c where c.status = :status and c.proposalJson is null "
                        + "order by c.registeredAt, c.id", UUID.class)
                .setParameter("status", ClaimStatus.AWAITING_ADJUSTER)
                .getResultList();
    }

    /**
     * Lists the claims that have been {@code ASSESSING} since before a given instant, or with no start instant.
     *
     * @param cutoff the instant before which the assessment must have started
     * @return the claims, empty when there are none
     */
    public static List<ClaimEntity> assessingSince(Instant cutoff) {
        return list("status = ?1 and (assessingSince is null or assessingSince < ?2)", ClaimStatus.ASSESSING, cutoff);
    }

    /**
     * Lists the ids of the {@code REGISTERED} claims the recovery job may assess, oldest first. A claim with a
     * next-attempt time is due when that time has come; a claim without one is due when it was registered before
     * the cutoff.
     *
     * @param cutoff the instant before which a claim without a next-attempt time must have been registered
     * @param now the instant a next-attempt time must not be after
     * @param limit the largest number of ids to return
     * @return the ids, empty when there are none
     */
    public static List<UUID> dueForAssessment(Instant cutoff, Instant now, int limit) {
        return getEntityManager().createQuery(
                "select c.id from ClaimEntity c where c.status = :status "
                        + "and ((c.nextAttemptAt is null and c.registeredAt < :cutoff) or c.nextAttemptAt <= :now) "
                        + "order by coalesce(c.nextAttemptAt, c.registeredAt), c.id", UUID.class)
                .setParameter("status", ClaimStatus.REGISTERED)
                .setParameter("cutoff", cutoff)
                .setParameter("now", now)
                .setMaxResults(limit)
                .getResultList();
    }

    /**
     * Moves a claim from {@code REGISTERED} to {@code ASSESSING} in one conditional update, so only one caller wins.
     * Counts the assessment and clears the next-attempt time.
     *
     * @param id the claim id
     * @param since the start of the assessment
     * @return {@code true} when this call moved the claim, {@code false} when it was not {@code REGISTERED}
     */
    public static boolean startAssessment(UUID id, Instant since) {
        return getEntityManager().createQuery(
                "update versioned ClaimEntity set status = :assessing, assessingSince = :since, "
                        + "assessmentAttempts = assessmentAttempts + 1, nextAttemptAt = null "
                        + "where id = :id and status = :registered")
                .setParameter("assessing", ClaimStatus.ASSESSING)
                .setParameter("since", since)
                .setParameter("id", id)
                .setParameter("registered", ClaimStatus.REGISTERED)
                .executeUpdate() == 1;
    }

    /**
     * The condition shared by the decided-claims queries. An unset filter sets its flag and keeps every claim.
     * A flag is used because PostgreSQL cannot type a bare {@code ? is null}.
     */
    private static final String DECIDED_WHERE = "c.decisionOutcome is not null "
            + "and lower(trim(c.garageName)) = :garage "
            + "and (:anyIncidentType = true or c.incidentType = :incidentType) "
            + "and (:noFrom = true or c.decidedAt >= :from) "
            + "and (:noTo = true or c.decidedAt < :to)";

    /**
     * Which decided claims to keep: the claims of one garage, decided in a period.
     *
     * @param garage the garage name, compared after trimming and ignoring case
     * @param incidentType the incident type to keep, or {@code null} for every type
     * @param from the first decision date to keep, or {@code null}
     * @param to the last decision date to keep, included, or {@code null}
     */
    public record DecidedFilter(String garage, IncidentType incidentType, LocalDate from, LocalDate to) {

        private <T> jakarta.persistence.TypedQuery<T> bind(jakarta.persistence.TypedQuery<T> query) {
            query.setParameter("garage", garage.strip().toLowerCase(Locale.ROOT));
            query.setParameter("anyIncidentType", incidentType == null);
            query.setParameter("incidentType", incidentType);
            query.setParameter("noFrom", from == null);
            query.setParameter("from", from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant());
            query.setParameter("noTo", to == null);
            query.setParameter("to", to == null ? null : to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
            return query;
        }
    }

    /**
     * The counts and totals of the decided claims that match a filter, computed by the database.
     *
     * @param decided the number of claims
     * @param approved how many were approved
     * @param rejected how many were rejected
     * @param approvedAmount the sum of the approved amounts
     * @param paidAmount the sum of the payments the bank accepted
     * @param perFraudLevel the number of claims per fraud level, every level present
     * @param automatic how many were decided by code
     * @param byAdjuster how many were decided by an adjuster
     * @param withRoutingReasons how many had at least one routing reason
     * @param perRoutingReason the number of claims per routing reason
     */
    public record DecidedTotals(long decided, long approved, long rejected, BigDecimal approvedAmount,
            BigDecimal paidAmount, Map<FraudLevel, Long> perFraudLevel, long automatic, long byAdjuster,
            long withRoutingReasons, Map<String, Long> perRoutingReason) {
    }

    /**
     * Counts and sums the decided claims that match a filter, in a few aggregate queries.
     *
     * @param filter which claims to keep
     * @return the totals, zero when no claim matches
     */
    public static DecidedTotals decidedTotals(DecidedFilter filter) {
        Object[] row = filter.bind(getEntityManager().createQuery(
                "select count(c), "
                        + "coalesce(sum(case when c.decisionOutcome = :approved then 1 else 0 end), 0), "
                        + "coalesce(sum(case when c.decisionOutcome = :rejected then 1 else 0 end), 0), "
                        + "coalesce(sum(case when c.decisionOutcome = :approved then c.decisionAmount "
                        + "else 0 end), 0), "
                        + "coalesce(sum(case when c.decisionAdjuster = :automatic then 1 else 0 end), 0), "
                        + "coalesce(sum(case when c.decisionAdjuster = :automatic then 0 else 1 end), 0), "
                        + "coalesce(sum(case when c.routingReasons is empty then 0 else 1 end), 0) "
                        + "from ClaimEntity c where " + DECIDED_WHERE, Object[].class))
                .setParameter("approved", ClaimOutcome.APPROVED)
                .setParameter("rejected", ClaimOutcome.REJECTED)
                .setParameter("automatic", ClaimAssessor.AUTOMATIC)
                .getSingleResult();
        Map<FraudLevel, Long> perFraudLevel = new EnumMap<>(FraudLevel.class);
        for (FraudLevel level : FraudLevel.values()) {
            perFraudLevel.put(level, 0L);
        }
        for (Object[] level : filter.bind(getEntityManager().createQuery(
                "select c.fraudLevel, count(c) from ClaimEntity c where " + DECIDED_WHERE
                        + " and c.fraudLevel is not null group by c.fraudLevel", Object[].class)).getResultList()) {
            perFraudLevel.put((FraudLevel) level[0], (Long) level[1]);
        }
        Map<String, Long> perReason = new LinkedHashMap<>();
        for (Object[] reason : filter.bind(getEntityManager().createQuery(
                "select r, count(distinct c.id) from ClaimEntity c join c.routingReasons r where " + DECIDED_WHERE
                        + " group by r order by r", Object[].class)).getResultList()) {
            perReason.put((String) reason[0], (Long) reason[1]);
        }
        BigDecimal paid = filter.bind(getEntityManager().createQuery(
                "select coalesce(sum(p.amount), 0) from PaymentEntity p where p.status = :paid and p.claimId in "
                        + "(select c.id from ClaimEntity c where " + DECIDED_WHERE + ")", BigDecimal.class))
                .setParameter("paid", PaymentStatus.PAID)
                .getSingleResult();
        return new DecidedTotals((Long) row[0], (Long) row[1], (Long) row[2], (BigDecimal) row[3], paid, perFraudLevel,
                (Long) row[4], (Long) row[5], (Long) row[6], perReason);
    }

    /**
     * Lists the ids of one page of the decided claims that match a filter, oldest decision first, ties by id.
     *
     * @param filter which claims to keep
     * @param page the page number, starting at 0
     * @param size the number of ids on a page
     * @return the ids, empty when there are none
     */
    public static List<UUID> decidedIds(DecidedFilter filter, int page, int size) {
        if ((long) page * size > Integer.MAX_VALUE) {
            return List.of();
        }
        return filter.bind(getEntityManager().createQuery(
                "select c.id from ClaimEntity c where " + DECIDED_WHERE + " order by c.decidedAt, c.id",
                UUID.class))
                .setFirstResult(page * size)
                .setMaxResults(size)
                .getResultList();
    }

    /**
     * Keeps the ids of claims decided by an adjuster.
     *
     * @param ids the claim ids to check
     * @return the ids decided by an adjuster, in the order of {@code ids}
     */
    public static List<UUID> adjusterDecided(List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Set<UUID> byAdjuster = new HashSet<>(getEntityManager().createQuery(
                "select c.id from ClaimEntity c where c.id in :ids and c.decisionAdjuster <> :automatic", UUID.class)
                .setParameter("ids", ids)
                .setParameter("automatic", ClaimAssessor.AUTOMATIC)
                .getResultList());
        return ids.stream().filter(byAdjuster::contains).toList();
    }

    /**
     * Reads a claim and locks it until the end of the transaction, so two decisions cannot both see it undecided.
     *
     * @param id the claim id
     * @return the claim, or {@code null} when there is none
     */
    public static ClaimEntity findForDecision(UUID id) {
        return findById(id, LockModeType.PESSIMISTIC_WRITE);
    }
}
