package org.acme.sdlc;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitHubRetryTest {

    final List<Duration> sleeps = new ArrayList<>();
    int calls;

    Supplier<String> failing(int times, String stderr) {
        return () -> {
            if (calls++ < times) {
                throw new Shell.Failed("gh pr list exited with 1", stderr);
            }
            return "ok";
        };
    }

    @Test
    void retriesATlsHandshakeTimeoutWithGrowingDelays() {
        var result = GitHub.retrying(failing(2, "Post \"https://api.github.com/graphql\": net/http: TLS handshake timeout\n"),
                true, sleeps::add);

        assertThat(result).isEqualTo("ok");
        assertThat(calls).isEqualTo(3);
        assertThat(sleeps).containsExactly(GitHub.RETRY_DELAYS.get(0), GitHub.RETRY_DELAYS.get(1));
    }

    @Test
    void retriesServerErrorsAndRateLimits() {
        assertThat(GitHub.retrying(failing(1, "HTTP 502: Bad Gateway (https://api.github.com/graphql)"), true, sleeps::add))
                .isEqualTo("ok");
        calls = 0;
        assertThat(GitHub.retrying(failing(1, "API rate limit exceeded for installation"), false, sleeps::add))
                .isEqualTo("ok");
    }

    @Test
    void doesNotRetryARealError() {
        assertThatThrownBy(() -> GitHub.retrying(failing(1, "HTTP 404: Not Found (https://api.github.com/repos/x/y/issues/9)"),
                true, sleeps::add)).isInstanceOf(Shell.Failed.class);
        assertThat(calls).isEqualTo(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void doesNotRetryAWriteThatMayHaveReachedGitHub() {
        // A 502 on a POST may still have created the comment: a retry could post it twice.
        assertThatThrownBy(() -> GitHub.retrying(failing(1, "HTTP 502: Bad Gateway"), false, sleeps::add))
                .isInstanceOf(Shell.Failed.class);
        assertThat(calls).isEqualTo(1);
    }

    @Test
    void givesUpAfterTheLastDelay() {
        assertThatThrownBy(() -> GitHub.retrying(failing(100, "net/http: TLS handshake timeout"), true, sleeps::add))
                .isInstanceOf(Shell.Failed.class);
        assertThat(calls).isEqualTo(GitHub.RETRY_DELAYS.size() + 1);
        assertThat(sleeps).isEqualTo(GitHub.RETRY_DELAYS);
    }
}
