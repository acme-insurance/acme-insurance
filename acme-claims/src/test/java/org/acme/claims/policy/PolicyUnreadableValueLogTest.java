package org.acme.claims.policy;

import io.quarkus.test.junit.QuarkusTest;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import static org.acme.claims.policy.PolicyChangeMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * An event with a value of the wrong type is rejected, and the log names the failure without the value, because the
 * events hold personal data.
 */
@QuarkusTest
class PolicyUnreadableValueLogTest {

    @ConfigProperty(name = "acme.policy.dead-letter-topic")
    String deadLetterTopic;

    @Test
    void ac5TheLogNamesTheFailureAndNotTheValue() {
        String id = UUID.randomUUID().toString();
        String secret = "SECRET-" + id;
        List<String> lines = new CopyOnWriteArrayList<>();
        SimpleFormatter formatter = new SimpleFormatter();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                StringBuilder line = new StringBuilder(record.getLoggerName()).append(' ')
                        .append(formatter.formatMessage(record));
                for (Throwable t = record.getThrown(); t != null; t = t.getCause()) {
                    line.append(' ').append(t);
                }
                lines.add(line.toString());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger root = Logger.getLogger("");
        root.addHandler(handler);
        try {
            String number = "BADLOG-" + id;
            String badValue = customer(number, secret, "Doe", 1).replace("\"source_lsn\":1", "\"source_lsn\":\"many\"");
            publish(CUSTOMER_TOPIC, key(number), badValue);

            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(
                    org.acme.claims.KafkaTopic.records(deadLetterTopic, record -> number.equals(unquote(record.key()))))
                    .hasSize(1));
            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(lines)
                    .anyMatch(line -> line.startsWith(UnreadablePolicyChangeHandler.class.getName())
                            && line.contains(CUSTOMER_TOPIC) && line.contains("InvalidFormatException")));
            assertThat(lines).noneMatch(line -> line.contains(secret));
        } finally {
            root.removeHandler(handler);
        }
    }

    private static String unquote(String key) {
        return key == null ? null : key.replace("\"", "");
    }
}
