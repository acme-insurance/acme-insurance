package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Checks the poll chains of the claim view on the pure ES module, through GraalJS, with a fake fetch and fake timers.
 */
class ClaimPollerTest {

    /**
     * Fake fetch and timers. Answers to /page-config come at once, claim answers wait for {@code respond}.
     */
    private static final String HARNESS = """
            const fetches = [];
            const timers = [];
            const view = {};
            const env = {
              fetch: (url) => {
                if (url === '/page-config') {
                  return Promise.resolve({ ok: true, status: 200,
                    json: async () => ({ pollIntervalMs: 1000, adjusterPollIntervalMs: 5000 }) });
                }
                return new Promise((resolve) => fetches.push({ url, resolve }));
              },
              setTimeout: (fn, delay) => { timers.push({ fn, delay, cleared: false, fired: false }); return timers.length - 1; },
              clearTimeout: (id) => { if (id !== undefined) timers[id].cleared = true; },
              isFinal: (status) => ['PAID', 'REJECTED', 'FAILED'].includes(status),
            };
            const respond = (index, status, body) => fetches[index].resolve({
              ok: status >= 200 && status < 300, status, json: async () => body });
            const live = () => timers.filter((t) => !t.cleared && !t.fired);
            const fire = (timer) => { timer.fired = true; timer.fn(); };
            const flush = async () => { for (let i = 0; i < 20; i++) await Promise.resolve(); };
            const poller = new ClaimPoller(view, env);
            """;

    private static Context context;
    private static String module;

    @BeforeAll
    static void load() throws IOException {
        try (InputStream in = ClaimPollerTest.class.getResourceAsStream("/web/app/claim-poller.js")) {
            module = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @AfterAll
    static void close() {
        if (context != null) {
            context.close();
        }
    }

    /**
     * Runs the scenario in a fresh context and returns the global {@code result} it sets.
     */
    private static String run(String scenario) {
        if (context != null) {
            context.close();
        }
        context = Context.newBuilder("js").allowExperimentalOptions(true)
                .option("js.esm-eval-returns-exports", "true").build();
        var exports = context.eval(Source.newBuilder("js", module, "claim-poller.mjs").buildLiteral());
        context.getBindings("js").putMember("ClaimPoller", exports.getMember("ClaimPoller"));
        context.eval("js", "globalThis.result = undefined;(async () => {" + HARNESS + scenario + "})()"
                + ".catch((e) => { globalThis.result = 'error: ' + e; });");
        return context.getBindings("js").getMember("result").asString();
    }

    private static String claim(String status) {
        return "{ id: 'x', status: '" + status + "' }";
    }

    @Test
    void ac1_backToTheFirstClaimRunsOnePollChain() {
        String result = run("""
                poller.start('A'); await flush();
                poller.start('B'); await flush();
                poller.start('A'); await flush();
                respond(0, 200, %s); await flush();
                const afterStale = [view.claim === undefined, live().length];
                respond(2, 200, %s); await flush();
                respond(1, 200, %s); await flush();
                result = [afterStale, live().length, view.claim.status, fetches.length].join('|');
                """.formatted(claim("SUBMITTED"), claim("SUBMITTED"), claim("SUBMITTED")));

        assertThat(result).isEqualTo("true,0|1|SUBMITTED|3");
    }

    @Test
    void ac1_theChainOfTheFirstLoadIsNotPolledTwice() {
        String result = run("""
                poller.start('A'); await flush();
                poller.start('B'); await flush();
                poller.start('A'); await flush();
                respond(0, 200, %s); respond(2, 200, %s); await flush();
                fire(live()[0]); await flush();
                respond(3, 200, %s); await flush();
                result = [live().length, fetches.length].join('|');
                """.formatted(claim("SUBMITTED"), claim("SUBMITTED"), claim("SUBMITTED")));

        assertThat(result).isEqualTo("1|4");
    }

    @Test
    void ac2_anOlderAnswerSetsNoClaimAndStartsNoTimer() {
        String result = run("""
                poller.start('A'); await flush();
                poller.start('A'); await flush();
                respond(0, 200, %s); await flush();
                result = [view.claim === undefined, live().length].join('|');
                """.formatted(claim("SUBMITTED")));

        assertThat(result).isEqualTo("true|0");
    }

    @Test
    void ac2_anOlderNotFoundAnswerIsDropped() {
        String result = run("""
                poller.start('A'); await flush();
                poller.start('B'); await flush();
                respond(0, 404, {}); await flush();
                result = String(view.notFound);
                """);

        assertThat(result).isEqualTo("false");
    }

    @Test
    void ac2_anOlderRejectionAnswerChangesNothingAfterANewStart() {
        String result = run("""
                poller.start('A'); await flush();
                respond(0, 200, %s); await flush();
                poller.start('B'); await flush();
                view.processing = true;
                respond(1, 200, [{ status: 'REJECTED', rejectionReason: 'x' }]); await flush();
                result = [view.processing, view.rejection === undefined, live().length].join('|');
                """.formatted(claim("PAYMENT_REJECTED")));

        assertThat(result).isEqualTo("true|true|0");
    }

    @Test
    void ac3_aSelectedClaimIsPolledAtTheConfiguredInterval() {
        String result = run("""
                poller.start('A'); await flush();
                respond(0, 200, %s); await flush();
                const first = live()[0].delay;
                fire(live()[0]); await flush();
                respond(1, 200, %s); await flush();
                const second = live().length;
                fire(live()[0]); await flush();
                respond(2, 200, %s); await flush();
                result = [first, second, live().length, view.claim.status, fetches[2].url].join('|');
                """.formatted(claim("SUBMITTED"), claim("SUBMITTED"), claim("PAID")));

        assertThat(result).isEqualTo("1000|1|0|PAID|/api/claims/claims/A");
    }

    @Test
    void ac3_aClaimWaitingForAnAdjusterIsPolledMoreSlowly() {
        String result = run("""
                poller.start('A'); await flush();
                respond(0, 200, %s); await flush();
                result = String(live()[0].delay);
                """.formatted(claim("AWAITING_ADJUSTER")));

        assertThat(result).isEqualTo("5000");
    }

    @Test
    void ac3_anUnknownClaimIsReportedAndNotPolled() {
        String result = run("""
                poller.start('A'); await flush();
                respond(0, 404, {}); await flush();
                result = [view.notFound, live().length].join('|');
                """);

        assertThat(result).isEqualTo("true|0");
    }

    @Test
    void ac3_aFailedPollShowsTheErrorAndRetriesWithBackoff() {
        String result = run("""
                poller.start('A'); await flush();
                respond(0, 500, {}); await flush();
                result = [view.error, live().length, live()[0].delay].join('|');
                """);

        assertThat(result).isEqualTo("Claims answered 500|1|2000");
    }

    @Test
    void ac3_reloadPollsTheSameClaimAgainAfterTheInterval() {
        String result = run("""
                poller.start('A'); await flush();
                respond(0, 200, %s); await flush();
                poller.reload();
                const timersAfter = live().length;
                fire(live()[0]); await flush();
                result = [timersAfter, fetches.length, fetches[1].url].join('|');
                """.formatted(claim("SUBMITTED")));

        assertThat(result).isEqualTo("1|2|/api/claims/claims/A");
    }
}
