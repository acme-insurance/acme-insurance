package org.acme.console;

import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.CoverageStep;
import org.acme.api.claims.CustomerStep;
import org.acme.api.claims.DamageStep;
import org.acme.api.claims.EstimateStep;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.FraudStep;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.ProposalResponse;
import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;

/**
 * Starts one stub HTTP server per target application. A stub answers every path with a JSON body that names the
 * application and the path it received. The path {@code /missing} answers 404 and {@code /slow} answers after 5 seconds.
 */
public class StubUpstreams implements QuarkusTestResourceLifecycleManager {

    /**
     * Id of Marie's claim: Claims answers it with {@link #MARIE_CLAIM_JSON}.
     */
    public static final String MARIE_CLAIM_ID = "7d0f1c52-3a6e-4b0e-9a55-0c1d2e3f4a5b";

    /**
     * Id that Claims does not know: Claims answers 404.
     */
    public static final String UNKNOWN_CLAIM_ID = "00000000-0000-0000-0000-000000000000";

    /**
     * Marie's claim as Claims serves it: awaiting the adjuster, with a full proposal.
     */
    public static final String MARIE_CLAIM_JSON = marieClaimJson();

    /**
     * The audit trail of Marie's claim as Claims serves it: entries from four actors.
     */
    public static final String MARIE_AUDIT_JSON = "["
            + "{\"actor\":\"ClaimRouter\",\"action\":\"ROUTED\",\"details\":\"{\\\"route\\\":\\\"adjuster\\\"}\",\"recordedAt\":\"2026-11-02T10:00:03Z\"},"
            + "{\"actor\":\"CoverageChecker\",\"action\":\"COVERAGE_CHECKED\",\"details\":\"{\\\"covered\\\":true}\",\"recordedAt\":\"2026-11-02T10:00:01Z\"},"
            + "{\"actor\":\"FraudScorer\",\"action\":\"FRAUD_SCORED\",\"details\":\"{\\\"level\\\":\\\"MEDIUM\\\"}\",\"recordedAt\":\"2026-11-02T10:00:02Z\"},"
            + "{\"actor\":\"DamageAssessor\",\"action\":\"DAMAGE_ASSESSED\",\"details\":\"<b>not html</b>\",\"recordedAt\":\"2026-11-02T10:00:00Z\"}"
            + "]";

    private static String marieClaimJson() {
        var estimate = new EstimateStep("Garage Dupont", "AB-123-CD",
                List.of(new EstimateStep.LineItem("Bumper", new BigDecimal("1900.00")),
                        new EstimateStep.LineItem("Labour", new BigDecimal("3500.00"))),
                new BigDecimal("5400.00"), "EUR", true, "The line items add up to the total.", false);
        var damage = new DamageStep("collision", "MODERATE", List.of("front bumper"), true,
                "The photos show front damage, as described.", false);
        var coverage = new CoverageStep(true, new BigDecimal("4800.00"), new BigDecimal("600.00"),
                "Comprehensive cover applies; the deductible is 600.");
        var fraud = new FraudStep(FraudLevel.MEDIUM, List.of("claim close to policy start"),
                "One weak signal, so an adjuster looks at it.");
        var customer = new CustomerStep(List.of("car", "home", "life"), 9, ValueTier.HIGH, RetentionRisk.MEDIUM,
                "Long-standing customer with three contracts.");
        var claim = new ClaimResponse(UUID.fromString(MARIE_CLAIM_ID), "POL-0001", LocalDate.of(2026, 11, 2),
                IncidentType.HAIL, "Hail damaged the front of the car.", List.of(), ClaimStatus.AWAITING_ADJUSTER,
                new ProposalResponse(estimate, damage, coverage, fraud, customer), null, null,
                new BigDecimal("4800.00"));
        return new ObjectMapper().writeValueAsString(claim);
    }

    private final List<HttpServer> servers = new ArrayList<>();

    @Override
    public Map<String, String> start() {
        return Map.of(
                "acme.console.claims-url", startStub("claims"),
                "acme.console.pricing-url", startStub("pricing"),
                "acme.console.crm-url", startStub("crm"));
    }

    private String startStub(String app) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getRawPath();
                String query = exchange.getRequestURI().getRawQuery();
                if (path.endsWith("/slow")) {
                    try {
                        Thread.sleep(5_000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                boolean marie = app.equals("claims") && path.equals("/claims/" + MARIE_CLAIM_ID);
                boolean missing = path.endsWith("/missing") || path.equals("/claims/" + UNKNOWN_CLAIM_ID);
                boolean audit = app.equals("claims") && path.equals("/claims/" + MARIE_CLAIM_ID + "/audit");
                String body = audit ? MARIE_AUDIT_JSON : marie ? MARIE_CLAIM_JSON : missing
                        ? "{\"error\":\"not here\"}"
                        : "{\"app\":\"" + app + "\",\"path\":\"" + path + "\",\"query\":\"" + (query == null ? "" : query) + "\"}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(missing ? 404 : 200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                } catch (IOException ignored) {
                    // the caller gave up (timeout test)
                }
            });
            server.start();
            servers.add(server);
            return "http://localhost:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void stop() {
        servers.forEach(server -> server.stop(0));
    }
}
