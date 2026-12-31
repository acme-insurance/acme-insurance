package org.acme.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks the Docker Compose "prod" setup by scanning its files. It does not start the stack.
 */
class ComposeSetupTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final List<String> APPS = List.of("acme-claims", "acme-pricing", "acme-crm");
    private static final Map<String, String> PORTS = Map.of("acme-claims", "8080", "acme-pricing", "8085", "acme-crm", "8090");
    private static final String LOCAL_PASSWORD = "acme";

    @Test
    void composeDefinesApplicationsKafkaAndPostgres() throws IOException {
        Map<String, Object> services = services();

        assertThat(services).containsKeys("acme-claims", "acme-pricing", "acme-crm", "kafka", "postgres");
        for (String app : APPS) {
            Map<String, Object> service = service(app);
            assertThat(build(service)).as("%s build context", app).isEqualTo(app);
            assertThat(ports(service)).as("%s ports", app).anyMatch(p -> p.startsWith(PORTS.get(app) + ":"));
        }
        assertThat(String.valueOf(service("kafka").get("image"))).contains("kafka");
        assertThat(String.valueOf(service("postgres").get("image"))).contains("postgres");
        assertThat(services.keySet().stream().filter(n -> n.contains("kafka"))).hasSize(1);
        assertThat(services.keySet().stream().filter(n -> n.contains("postgres"))).hasSize(1);

        String initScript = Files.readString(ROOT.resolve("compose.yaml"));
        for (String app : APPS) {
            assertThat(initScript).containsPattern("(?i)CREATE\\s+DATABASE\\s+\"?" + app.replace('-', '_') + "\"?");
        }
    }

    @Test
    void applicationsSetConnectionsAndClaimsPassesTheKeyFromTheShell() throws IOException {
        for (String app : APPS) {
            Map<String, String> env = environment(service(app));
            assertThat(env).as("%s environment", app).containsKeys("QUARKUS_DATASOURCE_JDBC_URL",
                    "QUARKUS_DATASOURCE_USERNAME", "QUARKUS_DATASOURCE_PASSWORD", "KAFKA_BOOTSTRAP_SERVERS");
            assertThat(env.get("QUARKUS_DATASOURCE_JDBC_URL")).contains("postgres").contains(app.replace('-', '_'));
            assertThat(env.get("KAFKA_BOOTSTRAP_SERVERS")).startsWith("kafka:");
        }
        assertThat(rawEnvironment(service("acme-claims"))).contains("OPENAI_API_KEY").doesNotContain("OPENAI_API_KEY=");
        assertThat(rawEnvironment(service("acme-crm"))).contains("OPENAI_API_KEY").doesNotContain("OPENAI_API_KEY=");
        assertThat(rawEnvironment(service("acme-pricing"))).contains("OPENAI_API_KEY").doesNotContain("OPENAI_API_KEY=");
    }

    @Test
    void claimsTakesTheModelBaseUrlFromTheShellAndReachesTheHost() throws IOException {
        Map<String, String> env = environment(service("acme-claims"));
        assertThat(env.get("QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL"))
                .isEqualTo("${QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL:-https://api.openai.com/v1/}");
        assertThat(extraHosts(service("acme-claims"))).contains("host.docker.internal:host-gateway");
    }

    @Test
    void theE2eModuleIsOnlyInTheE2eProfile() throws IOException {
        String pom = Files.readString(ROOT.resolve("pom.xml"));
        int profile = pom.indexOf("<id>e2e</id>");
        assertThat(profile).isPositive();
        assertThat(pom.indexOf("<module>acme-e2e</module>")).isGreaterThan(profile);
        assertThat(pom.substring(0, profile)).doesNotContain("acme-e2e");
        assertThat(Files.readString(ROOT.resolve("acme-e2e/pom.xml"))).contains("<artifactId>acme-api</artifactId>")
                .doesNotContain("<artifactId>acme-claims</artifactId>").doesNotContain("<artifactId>acme-pricing</artifactId>")
                .doesNotContain("<artifactId>acme-crm</artifactId>").doesNotContain("<artifactId>acme-middleware</artifactId>");
    }

    @Test
    void modulesUpdateTheSchemaInProdAndBuildFromFastJar() throws IOException {
        for (String app : APPS) {
            String properties = Files.readString(ROOT.resolve(app + "/src/main/resources/application.properties"));
            if (!"acme-crm".equals(app) && !"acme-claims".equals(app) && !"acme-pricing".equals(app)) {
                // CRM, Claims and Pricing already moved to Flyway migrations (ADR 0018).
                assertThat(properties).contains("%prod.quarkus.hibernate-orm.schema-management.strategy=update");
            }
            assertThat(properties).doesNotContain("comes with the Docker Compose setup");

            String dockerfile = Files.readString(ROOT.resolve(app + "/Dockerfile"));
            assertThat(dockerfile).contains("target/quarkus-app/lib/").contains("target/quarkus-app/quarkus-run.jar")
                    .contains("target/quarkus-app/app/").contains("target/quarkus-app/quarkus/");
        }
    }

    @Test
    void filesHoldNoKeyNoOtherPasswordAndNoOutsideHost() throws IOException {
        String compose = Files.readString(ROOT.resolve("compose.yaml"));
        assertThat(compose).doesNotContainPattern("sk-[A-Za-z0-9_-]{8,}");
        assertThat(compose).doesNotContainPattern("(?i)api[_-]?key[ \\t]*[:=][ \\t]*\\S+");

        for (String app : APPS) {
            Map<String, String> env = environment(service(app));
            assertThat(env.get("QUARKUS_DATASOURCE_PASSWORD")).isEqualTo(LOCAL_PASSWORD);
            env.forEach((name, value) -> {
                if (name.toUpperCase().contains("PASSWORD")) {
                    assertThat(value).isEqualTo(LOCAL_PASSWORD);
                }
            });
        }
        assertThat(environment(service("postgres")).get("POSTGRES_PASSWORD")).isEqualTo(LOCAL_PASSWORD);

        List<String> files = new java.util.ArrayList<>(List.of("compose.yaml"));
        for (String app : APPS) {
            files.add(app + "/Dockerfile");
            files.add(app + "/src/main/resources/application.properties");
        }
        Pattern host = Pattern.compile("(?:https?://|jdbc:postgresql://|\\w@)([A-Za-z0-9.-]+)");
        for (String file : files) {
            var matcher = host.matcher(Files.readString(ROOT.resolve(file)));
            while (matcher.find()) {
                assertThat(matcher.group(1)).as("host in %s", file)
                        .isIn("kafka", "postgres", "lgtm", "localhost", "acme-claims", "acme-pricing", "acme-crm",
                                "quarkus.io", "www.hadronic.com", "api.openai.com");
            }
        }
    }

    @Test
    void dockerfilesRunAsANonRootUserBeforeTheEntrypoint() throws IOException {
        for (String app : APPS) {
            List<String> lines = Files.readAllLines(ROOT.resolve(app + "/Dockerfile")).stream().map(String::strip).toList();
            List<String> users = lines.stream().filter(l -> l.matches("(?i)USER\\s+.*")).toList();
            assertThat(users).as("%s USER lines", app).isNotEmpty();
            String user = users.getLast().split("\\s+")[1];
            assertThat(user.split(":")[0]).as("%s user", app).isNotEqualToIgnoringCase("root").isNotEqualTo("0");
            int userLine = lines.lastIndexOf(users.getLast());
            int entrypoint = lines.indexOf(lines.stream().filter(l -> l.startsWith("ENTRYPOINT")).findFirst().orElseThrow());
            assertThat(userLine).as("%s USER before ENTRYPOINT", app).isLessThan(entrypoint);
        }
    }

    @Test
    void dockerfilesCopyApplicationFilesOwnedByTheRunUser() throws IOException {
        for (String app : APPS) {
            List<String> lines = Files.readAllLines(ROOT.resolve(app + "/Dockerfile")).stream().map(String::strip).toList();
            String user = lines.stream().filter(l -> l.matches("(?i)USER\\s+.*")).reduce((a, b) -> b).orElseThrow()
                    .split("\\s+")[1].split(":")[0];
            List<String> copies = lines.stream().filter(l -> l.startsWith("COPY ")).toList();
            assertThat(copies).as("%s COPY lines", app).isNotEmpty()
                    .allMatch(l -> l.matches("COPY --chown=" + Pattern.quote(user) + "(:\\S+)? .*"));
        }
    }

    @Test
    void readmeProdSectionNamesTheCommandsAndTheKey() throws IOException {
        String readme = Files.readString(ROOT.resolve("README.md"));
        assertThat(readme).contains("mvn package").contains("docker compose up -d").contains("OPENAI_API_KEY");
        assertThat(readme.indexOf("docker compose up -d")).isGreaterThan(readme.indexOf("mvn package"));
    }

    @Test
    void composeRunsTheConsoleOnPort8070BuiltFromItsModule() throws IOException {
        Map<String, Object> console = service("acme-console");

        assertThat(console).isNotNull();
        assertThat(build(console)).isEqualTo("acme-console");
        assertThat(ports(console)).anyMatch(p -> p.startsWith("8070:"));
    }

    @Test
    void consolePointsAtTheThreeApplicationsAndDependsOnThem() throws IOException {
        Map<String, Object> console = service("acme-console");
        Map<String, String> env = environment(console);

        assertThat(env).containsEntry("ACME_CONSOLE_CLAIMS_URL", "http://acme-claims:8080")
                .containsEntry("ACME_CONSOLE_PRICING_URL", "http://acme-pricing:8085")
                .containsEntry("ACME_CONSOLE_CRM_URL", "http://acme-crm:8090");
        assertThat(dependsOn(console)).contains("acme-claims", "acme-pricing", "acme-crm");
    }

    @Test
    void consoleDockerfileExposesPort8070() throws IOException {
        Path dockerfile = ROOT.resolve("acme-console/Dockerfile");

        assertThat(dockerfile).exists();
        String content = Files.readString(dockerfile);
        assertThat(content).containsPattern("(?m)^EXPOSE\\s+8070\\s*$")
                .contains("target/quarkus-app/quarkus-run.jar").contains("ENTRYPOINT");
    }

    @Test
    void consoleHealthcheckMatchesTheClaimsHealthcheckOnItsOwnPort() throws IOException {
        Map<String, Object> console = healthcheck("acme-console");
        Map<String, Object> claims = healthcheck("acme-claims");

        assertThat(console.get("test")).isEqualTo(List.of("CMD-SHELL", "curl -fs http://localhost:8070/q/health/ready > /dev/null"));
        for (String key : List.of("interval", "timeout", "retries", "start_period")) {
            assertThat(console.get(key)).as(key).isNotNull().isEqualTo(claims.get(key));
        }
    }

    @Test
    void consoleWaitsForTheThreeApplicationsToBeHealthy() throws IOException {
        Object dependsOn = service("acme-console").get("depends_on");

        assertThat(dependsOn).isInstanceOf(Map.class);
        Map<?, ?> conditions = (Map<?, ?>) dependsOn;
        for (String app : APPS) {
            assertThat(conditions.get(app)).as(app).isEqualTo(Map.of("condition", "service_healthy"));
        }
    }

    @Test
    void applicationsCheckReadinessOnTheirOwnPort() throws IOException {
        for (String app : APPS) {
            assertThat(healthcheck(app).get("test"))
                    .as(app)
                    .isEqualTo(List.of("CMD-SHELL", "curl -fs http://localhost:" + PORTS.get(app) + "/q/health/ready > /dev/null"));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> healthcheck(String name) throws IOException {
        return (Map<String, Object>) service(name).get("healthcheck");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> services() throws IOException {
        Map<String, Object> compose = new Yaml().load(Files.readString(ROOT.resolve("compose.yaml")));
        return (Map<String, Object>) compose.get("services");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> service(String name) throws IOException {
        return (Map<String, Object>) services().get(name);
    }

    @SuppressWarnings("unchecked")
    private static String build(Map<String, Object> service) {
        Object build = service.get("build");
        return build instanceof Map<?, ?> m ? String.valueOf(((Map<String, Object>) m).get("context"))
                : String.valueOf(build);
    }

    @SuppressWarnings("unchecked")
    private static List<String> extraHosts(Map<String, Object> service) {
        return ((List<Object>) service.getOrDefault("extra_hosts", List.of())).stream().map(String::valueOf).toList();
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<String> dependsOn(Map<String, Object> service) {
        Object dependsOn = service.get("depends_on");
        if (dependsOn instanceof Map<?, ?> m) {
            return m.keySet().stream().map(String::valueOf).collect(java.util.stream.Collectors.toSet());
        }
        return new java.util.HashSet<>((List<String>) dependsOn);
    }

    @SuppressWarnings("unchecked")
    private static List<String> ports(Map<String, Object> service) {
        return ((List<Object>) service.get("ports")).stream().map(String::valueOf).toList();
    }

    /**
     * Environment as a list of NAME or NAME=value entries.
     */
    @SuppressWarnings("unchecked")
    private static List<String> rawEnvironment(Map<String, Object> service) {
        Object env = service.get("environment");
        if (env instanceof Map<?, ?> m) {
            return ((Map<Object, Object>) m).entrySet().stream()
                    .map(e -> e.getValue() == null ? String.valueOf(e.getKey()) : e.getKey() + "=" + e.getValue()).toList();
        }
        return ((List<Object>) env).stream().map(String::valueOf).toList();
    }

    private static Map<String, String> environment(Map<String, Object> service) {
        Map<String, String> result = new java.util.LinkedHashMap<>();
        for (String entry : rawEnvironment(service)) {
            int i = entry.indexOf('=');
            result.put(i < 0 ? entry : entry.substring(0, i), i < 0 ? "" : entry.substring(i + 1));
        }
        return result;
    }
}
