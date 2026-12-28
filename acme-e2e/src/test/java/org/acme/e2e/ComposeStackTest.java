package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the timeout of the Compose calls without Docker, with plain shell commands.
 */
class ComposeStackTest {

    @AfterEach
    void clearProperty() {
        System.clearProperty(ComposeStack.TIMEOUT_PROPERTY);
    }

    /**
     * AC1.
     */
    @Test
    void aCommandThatOutlivesTheTimeoutIsDestroyedAndReported(@TempDir Path directory) throws IOException {
        Path pidFile = directory.resolve("pid");
        Duration timeout = Duration.ofSeconds(2);
        assertThatThrownBy(() -> ComposeStack.run(timeout, Map.of(), List.of("sh", "-c", "echo $$ > " + pidFile + "; exec sleep 30")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sleep 30")
                .hasMessageContaining(timeout.toString());
        long pid = Long.parseLong(Files.readString(pidFile).trim());
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).isFalse());
    }

    /**
     * AC2.
     */
    @Test
    void aCommandThatExitsZeroInTimeReturns() {
        assertThatCode(() -> ComposeStack.run(Duration.ofSeconds(10), Map.of(), List.of("true"))).doesNotThrowAnyException();
    }

    /**
     * AC3.
     */
    @Test
    void upDefaultsToTenMinutes() {
        assertThat(ComposeStack.upTimeout()).isEqualTo(Duration.ofMinutes(10));
    }

    /**
     * AC4.
     */
    @Test
    void restartAndDownDefaultToTheShorterConstant() {
        assertThat(ComposeStack.shortTimeout()).isEqualTo(ComposeStack.SHORT_TIMEOUT).isLessThan(ComposeStack.UP_TIMEOUT);
    }

    /**
     * AC5.
     */
    @Test
    void theSystemPropertyOverridesEveryTimeout() {
        System.setProperty(ComposeStack.TIMEOUT_PROPERTY, "PT42S");
        assertThat(ComposeStack.upTimeout()).isEqualTo(Duration.ofSeconds(42));
        assertThat(ComposeStack.shortTimeout()).isEqualTo(Duration.ofSeconds(42));
    }

    /**
     * AC1 of the malformed timeout: the message names the property and the value.
     */
    @Test
    void aMalformedTimeoutNamesThePropertyAndTheValue() {
        System.setProperty(ComposeStack.TIMEOUT_PROPERTY, "10 minutes");
        assertThatThrownBy(ComposeStack::upTimeout)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(ComposeStack.TIMEOUT_PROPERTY)
                .hasMessageContaining("10 minutes");
    }

    /**
     * AC2 of the malformed timeout: zero and negative values are rejected.
     */
    @ParameterizedTest
    @ValueSource(strings = { "PT0S", "PT-5S" })
    void aTimeoutThatIsNotPositiveNamesThePropertyAndTheValue(String value) {
        System.setProperty(ComposeStack.TIMEOUT_PROPERTY, value);
        assertThatThrownBy(ComposeStack::shortTimeout)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(ComposeStack.TIMEOUT_PROPERTY)
                .hasMessageContaining(value);
    }

    /**
     * AC1, without Docker: the logs of the command are saved in a file named after the test class.
     */
    @Test
    void downSavesTheLogsInAFileNamedAfterTheTestClass(@TempDir Path directory) throws IOException {
        Path marker = directory.resolve("removed");
        ComposeStack.down(ComposeStackTest.class, directory.resolve("logs"),
                List.of("sh", "-c", "echo 'acme-claims  | started'; echo 'acme-pricing | started'; echo 'acme-crm | started'"),
                List.of("touch", marker.toString()));
        assertThat(Files.readString(directory.resolve("logs").resolve(ComposeStackTest.class.getName() + ".log")))
                .contains("acme-claims", "acme-pricing", "acme-crm");
        assertThat(marker).exists();
    }

    /**
     * AC2.
     */
    @Test
    void downRemovesTheStackAndDoesNotThrowWhenTheLogsFail(@TempDir Path directory) {
        Path marker = directory.resolve("removed");
        assertThatCode(() -> ComposeStack.down(ComposeStackTest.class, directory.resolve("logs"),
                List.of("sh", "-c", "echo partial; exit 3"), List.of("touch", marker.toString())))
                .doesNotThrowAnyException();
        assertThat(marker).exists();
    }

    /**
     * AC2: the logs command that cannot start does not stop the removal either.
     */
    @Test
    void downRemovesTheStackWhenTheLogsCommandDoesNotExist(@TempDir Path directory) {
        Path marker = directory.resolve("removed");
        assertThatCode(() -> ComposeStack.down(ComposeStackTest.class, directory.resolve("logs"),
                List.of("no-such-command-for-acme"), List.of("touch", marker.toString())))
                .doesNotThrowAnyException();
        assertThat(marker).exists();
    }

    /**
     * AC1: an interrupt during the logs step does not stop the removal.
     */
    @Test
    void downRemovesTheStackWhenTheLogsStepIsInterrupted(@TempDir Path directory) {
        Path marker = directory.resolve("removed");
        try {
            Thread.currentThread().interrupt();
            assertThatCode(() -> ComposeStack.down(ComposeStackTest.class, directory.resolve("logs"),
                    List.of("sleep", "30"), List.of("touch", marker.toString())))
                    .doesNotThrowAnyException();
        } finally {
            Thread.interrupted();
        }
        assertThat(marker).exists();
    }

    /**
     * AC2: the interrupt flag is set again when down returns.
     */
    @Test
    void downKeepsTheInterruptFlagWhenTheLogsStepIsInterrupted(@TempDir Path directory) {
        boolean interrupted;
        try {
            Thread.currentThread().interrupt();
            ComposeStack.down(ComposeStackTest.class, directory.resolve("logs"),
                    List.of("sleep", "30"), List.of("true"));
        } finally {
            interrupted = Thread.interrupted();
        }
        assertThat(interrupted).isTrue();
    }

    /**
     * AC1 of the timeout of each command: up removes the old stack with the short timeout, then starts with the long one.
     */
    @Test
    void upRemovesTheOldStackAndItsVolumesBeforeItStarts() {
        List<Duration> timeouts = new ArrayList<>();
        List<List<String>> commands = new ArrayList<>();
        ComposeStack.up("http://localhost:1", Map.of(), (timeout, environment, command, output) -> {
            timeouts.add(timeout);
            commands.add(command);
        });
        assertThat(commands).containsExactly(List.of("docker", "compose", "down", "-v"),
                List.of("docker", "compose", "up", "-d", "--build", "--wait"));
        assertThat(timeouts).containsExactly(ComposeStack.shortTimeout(), ComposeStack.upTimeout());
    }

    /**
     * AC2 of the timeout of each command: restartClaims uses the short timeout.
     */
    @Test
    void restartClaimsPassesTheShortTimeout() {
        List<Duration> timeouts = new ArrayList<>();
        ComposeStack.restartClaims((timeout, environment, command, output) -> timeouts.add(timeout));
        assertThat(timeouts).containsExactly(ComposeStack.shortTimeout());
    }

    /**
     * AC3 of the timeout of each command: down uses the short timeout for the logs and for the removal.
     */
    @Test
    void downPassesTheShortTimeout() {
        List<Duration> timeouts = new ArrayList<>();
        ComposeStack.down(ComposeStackTest.class, (timeout, environment, command, output) -> timeouts.add(timeout));
        assertThat(timeouts).hasSize(2).containsOnly(ComposeStack.shortTimeout());
    }

    /**
     * AC1 of the timeout of stop: stop uses the short timeout and a command that stops the service.
     */
    @Test
    void stopPassesTheShortTimeoutAndStopsTheService() {
        List<Duration> timeouts = new ArrayList<>();
        List<List<String>> commands = new ArrayList<>();
        ComposeStack.stop("acme-crm", (timeout, environment, command, output) -> {
            timeouts.add(timeout);
            commands.add(command);
        });
        assertThat(timeouts).containsExactly(ComposeStack.shortTimeout());
        assertThat(commands).containsExactly(List.of("docker", "compose", "stop", "acme-crm"));
    }
}
