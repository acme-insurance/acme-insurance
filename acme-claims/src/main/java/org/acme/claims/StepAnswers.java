package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Stores the answer of each agent step and gives it back when the input of the agent is the same.
 */
@ApplicationScoped
public class StepAnswers {

    private static final Logger LOG = Logger.getLogger(StepAnswers.class);

    private final ObjectMapper mapper;

    public StepAnswers(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Returns the stored answer of the step when its input hash matches and it can be read; otherwise runs the
     * action and stores its answer, in its own transaction. An action that returns nothing stores nothing. A failure to read or to write the store never fails the
     * step: the agent is called, or the answer is not kept.
     *
     * @param claimId the claim
     * @param step the step name
     * @param input the input of the agent, hashed to tell whether an answer is still valid
     * @param type the type of the answer
     * @param action calls the agent
     * @param <T> the type of the answer
     * @return the answer
     */
    public <T> T reuseOrRun(UUID claimId, String step, Object input, Class<T> type, Supplier<T> action) {
        String hash = hash(input);
        T stored = read(claimId, step, hash, type);
        if (stored != null) {
            LOG.infof("Claim %s step %s reuses its stored answer", claimId, step);
            return stored;
        }
        T answer = action.get();
        if (answer != null) {
            store(claimId, step, hash, answer);
        }
        return answer;
    }

    private <T> T read(UUID claimId, String step, String hash, Class<T> type) {
        try {
            String json = QuarkusTransaction.requiringNew().call(() -> {
                StoredAnswer answer = StoredAnswer.of(claimId, step);
                return answer != null && answer.inputHash.equals(hash) ? answer.answerJson : null;
            });
            return json == null ? null : mapper.readValue(json, type);
        } catch (RuntimeException e) {
            LOG.warnf("Claim %s step %s: the stored answer cannot be read, the agent is called: %s", claimId, step,
                    e.getClass().getName());
            return null;
        }
    }

    private void store(UUID claimId, String step, String hash, Object answer) {
        try {
            String json = mapper.writeValueAsString(answer);
            QuarkusTransaction.requiringNew().run(() -> {
                StoredAnswer stored = StoredAnswer.of(claimId, step);
                if (stored == null) {
                    stored = new StoredAnswer();
                    stored.claimId = claimId;
                    stored.step = step;
                }
                stored.inputHash = hash;
                stored.answerJson = json;
                stored.persist();
            });
        } catch (RuntimeException e) {
            LOG.warnf("Claim %s step %s: the answer could not be stored: %s", claimId, step, e.getClass().getName());
        }
    }

    private String hash(Object input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsString(input).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
