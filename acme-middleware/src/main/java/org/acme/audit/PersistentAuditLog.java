package org.acme.audit;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.identity.CurrentActor;
import jakarta.transaction.Transactional;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Audit log stored in PostgreSQL through {@link AuditEntryEntity}.
 */
@ApplicationScoped
public class PersistentAuditLog implements AuditLog {

    private final CurrentActor currentActor;

    PersistentAuditLog(CurrentActor currentActor) {
        this.currentActor = currentActor;
    }

    /**
     * Length of the subject, actor and action columns in {@link AuditEntryEntity}.
     */
    static final int MAX_LENGTH = 200;

    private static final String AGENT_CALL = "agent-call";

    @Override
    @Transactional
    public void record(String subject, String actor, String action, String details) {
        requireText(subject, "subject");
        requireText(actor, "actor");
        requireText(action, "action");
        if (details == null) {
            throw new IllegalArgumentException("details must not be null");
        }
        lockSubject(subject);
        String previousHash = AuditEntryEntity.findNewestBySubject(subject).map(newest -> newest.hash).orElse(null);
        AuditEntryEntity row = new AuditEntryEntity();
        row.subject = subject;
        row.actor = actor;
        row.action = action;
        row.details = details;
        row.onBehalfOf = currentActor.person().orElse(null);
        row.workload = currentActor.workload();
        row.recordedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        row.hash = hash(row, previousHash);
        row.persist();
    }

    @Override
    @Transactional
    public List<AuditEntry> entriesOf(String subject) {
        return AuditEntryEntity.listBySubject(subject).stream()
                .map(PersistentAuditLog::toEntry)
                .toList();
    }

    @Override
    @Transactional
    public List<AgentCall> agentCalls(String actor, Instant from, Instant to, int limit) {
        return AuditEntryEntity.listWindow(AGENT_CALL, actor, from, to, limit).stream()
                .map(row -> new AgentCall(row.id, row.subject, row.actor, row.recordedAt, row.details))
                .toList();
    }

    @Override
    @Transactional
    public AuditChainCheck checkChain(String subject) {
        List<AuditEntry> unchecked = new ArrayList<>();
        String previousHash = null;
        boolean started = false;
        for (AuditEntryEntity row : AuditEntryEntity.listBySubject(subject)) {
            if (row.hash == null && !started) {
                unchecked.add(toEntry(row));
                continue;
            }
            if (row.hash == null || !row.hash.equals(hash(row, previousHash))) {
                return new AuditChainCheck(Optional.of(toEntry(row)), List.copyOf(unchecked));
            }
            started = true;
            previousHash = row.hash;
        }
        return new AuditChainCheck(Optional.empty(), List.copyOf(unchecked));
    }

    /**
     * Takes a lock on the subject that the database releases at the end of the transaction.
     */
    private static void lockSubject(String subject) {
        AuditEntryEntity.getEntityManager()
                .createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:subject, 0))")
                .setParameter("subject", subject)
                .getSingleResult();
    }

    private static AuditEntry toEntry(AuditEntryEntity row) {
        return new AuditEntry(row.id, row.subject, row.actor, row.action, row.details, row.recordedAt,
                row.onBehalfOf, row.workload);
    }

    private static String hash(AuditEntryEntity row, String previousHash) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
        List<String> fields = new ArrayList<>(List.of(row.subject, row.actor, row.action, row.details,
                row.recordedAt.getEpochSecond() + "." + row.recordedAt.getNano(),
                previousHash == null ? "" : previousHash));
        if (row.workload != null) {
            // Rows stored before the two columns existed have no workload and keep their old hash.
            fields.add(row.onBehalfOf == null ? "" : row.onBehalfOf);
            fields.add(row.workload);
        }
        for (String field : fields) {
            byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            digest.update(bytes);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(name + " must not be longer than " + MAX_LENGTH + " characters");
        }
    }
}
