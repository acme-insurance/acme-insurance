package org.acme.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecisionRequest;
import org.acme.api.claims.IncidentType;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.langchain4j.exception.RateLimitException;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/**
 * The span of a decision links to the trace that made the proposal (ADR 0016).
 */
@QuarkusTest
class DecisionTraceLinkTest {

    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Roof","amount":5100.00}]}
            """;
    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,"descriptionSteersModel":false,"rationale":"Many small round dents."}
            """;
    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["cover added 21 days before the incident"],"rationale":"Recent cover change."}
            """;
    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Three contracts, long tenure."}
            """;

    private final SdkTracerProvider tracers = SdkTracerProvider.builder()
            .addSpanProcessor(io.opentelemetry.sdk.trace.export.SimpleSpanProcessor
                    .create(io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter.create()))
            .build();

    @Inject
    ClaimService service;

    @Inject
    ClaimAssessor assessor;

    @Inject
    StubChatModel model;

    @AfterEach
    void reset() {
        model.reset();
        tracers.close();
    }

    @Test
    void ac1AnApprovalLinksToTheTraceOfTheProposal() {
        Span proposal = tracers.get("test").spanBuilder("assessment").startSpan();
        UUID id = awaiting(traceparentOf(proposal));

        List<LinkData> links = decideInNewTrace(id, ClaimOutcome.APPROVED);

        assertThat(links).hasSize(1);
        assertThat(links.getFirst().getSpanContext().getTraceId()).isEqualTo(proposal.getSpanContext().getTraceId());
        assertThat(links.getFirst().getSpanContext().getSpanId()).isEqualTo(proposal.getSpanContext().getSpanId());
    }

    @Test
    void ac2ARejectionLinksToTheTraceOfTheProposal() {
        Span proposal = tracers.get("test").spanBuilder("assessment").startSpan();
        UUID id = awaiting(traceparentOf(proposal));

        List<LinkData> links = decideInNewTrace(id, ClaimOutcome.REJECTED);

        assertThat(links).hasSize(1);
        assertThat(links.getFirst().getSpanContext().getTraceId()).isEqualTo(proposal.getSpanContext().getTraceId());
    }

    @Test
    void ac3TheLinkGoesToTheRunThatMadeTheProposal() {
        model.answerWith(new AnswerAfterRateLimit()::answer);
        Span first = tracers.get("test").spanBuilder("first run").startSpan();
        Span second = tracers.get("test").spanBuilder("second run").startSpan();
        UUID id = registered();

        try (Scope ignored = first.makeCurrent()) {
            assessor.assess(id);
        }
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).nextAttemptAt = Instant.now().minusSeconds(1));
        try (Scope ignored = second.makeCurrent()) {
            assessor.assess(id);
        }
        QuarkusTransaction.requiringNew().run(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).status = ClaimStatus.AWAITING_ADJUSTER);

        List<LinkData> links = decideInNewTrace(id, ClaimOutcome.REJECTED);

        assertThat(links).hasSize(1);
        assertThat(links.getFirst().getSpanContext().getTraceId()).isEqualTo(second.getSpanContext().getTraceId());
    }

    @Test
    void ac4ADecisionWithoutStoredTraceSucceedsWithoutLink() {
        UUID id = awaiting(null);

        List<LinkData> links = decideInNewTrace(id, ClaimOutcome.REJECTED);

        assertThat(links).isEmpty();
        assertThat(QuarkusTransaction.requiringNew().call(() ->
                ((ClaimEntity) ClaimEntity.findById(id)).status)).isEqualTo(ClaimStatus.REJECTED);
    }

    private List<LinkData> decideInNewTrace(UUID id, ClaimOutcome outcome) {
        Span request = tracers.get("test").spanBuilder("POST /claims/{id}/decision").startSpan();
        try (Scope ignored = request.makeCurrent()) {
            BigDecimal amount = outcome == ClaimOutcome.APPROVED ? new BigDecimal("4800.00") : null;
            service.decide(id, new DecisionRequest(outcome, amount, "j.dupont", "Checked."));
        } finally {
            request.end();
        }
        return ((ReadableSpan) request).toSpanData().getLinks();
    }

    private static String traceparentOf(Span span) {
        return "00-" + span.getSpanContext().getTraceId() + "-" + span.getSpanContext().getSpanId() + "-01";
    }

    private static UUID registered() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof, the hood and the windscreen";
            claim.documentIds = new ArrayList<>(
                    List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
            claim.status = ClaimStatus.REGISTERED;
            claim.persist();
            return claim.id;
        });
    }

    private static UUID awaiting(String traceparent) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.proposalTraceparent = traceparent;
            claim.persist();
            return claim.id;
        });
    }

    private static final class AnswerAfterRateLimit {
        private final AtomicInteger calls = new AtomicInteger();

        String answer(dev.langchain4j.model.chat.request.ChatRequest request) {
            if (calls.incrementAndGet() == 1) {
                throw new RateLimitException("slow down");
            }
            String prompt = request.messages().toString();
            if (prompt.contains("Extract the data of the garage estimate")) {
                return ESTIMATE_ANSWER;
            }
            if (prompt.contains("attached photos")) {
                return DAMAGE_ANSWER;
            }
            if (prompt.contains("score how suspicious")) {
                return FRAUD_ANSWER;
            }
            if (prompt.contains("what a customer is worth")) {
                return CUSTOMER_ANSWER;
            }
            throw new IllegalStateException("Unexpected prompt");
        }
    }
}
