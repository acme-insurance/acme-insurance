package org.acme.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.common.header.internals.RecordHeader;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;

class UnreadableMessageHandlerTest {

    @Test
    void ac2_returnsNullAndKeepsTheRawBytesInTheHeader() {
        var headers = new RecordHeaders();
        headers.add("deserialization-failure-data", "not json".getBytes(StandardCharsets.UTF_8));

        var before = new RecordHeaders();
        headers.forEach(h -> before.add(new RecordHeader(h.key(), h.value().clone())));

        var result = new UnreadableMessageHandler().handleDeserializationFailure("claim-approved", false,
                "deserializer", "not json".getBytes(StandardCharsets.UTF_8), new RuntimeException("bad"), headers);

        assertThat(result).isNull();
        assertThat(headers).isEqualTo(before);
    }
}
