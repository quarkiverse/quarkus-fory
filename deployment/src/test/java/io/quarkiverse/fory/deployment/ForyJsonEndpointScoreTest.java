package io.quarkiverse.fory.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.server.util.ScoreSystem;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.runtime.StartupEvent;
import io.quarkus.test.QuarkusDevModeTest;

/**
 * With {@code quarkus.fory.json.enabled=true}, {@code ForyJsonSerializer} must be resolved as the
 * single build-time writer for JSON endpoints. Because its {@code isWriteable} only accepted JSON
 * media types, Quarkus REST keeps a list of candidate writers per endpoint and reports
 * {@code Multiple writers set at build time: [io.quarkiverse.fory.ForyJsonSerializer,
 * org.jboss.resteasy.reactive.server.providers.serialisers.ServerStringMessageBodyHandler]} on the
 * Dev UI endpoint scores, meaning the writers are tried in order on every request.
 *
 * <p>
 * The endpoint score diagnostics are only computed for development mode deployments inside the
 * runtime class loader, so the startup observer in this test writes them to a temporary file that
 * the test class can read.
 */
public class ForyJsonEndpointScoreTest {

    private static final String VENDOR_JSON = "application/vnd.example+json";
    private static final String VENDOR_BODY = "{\"writer\":\"fallback\"}";
    private static final String PROBE_PATH_PROPERTY = "fory.json.endpoint.score.probe.path";

    @RegisterExtension
    static final QuarkusDevModeTest test = new QuarkusDevModeTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(HelloResource.class, ScoreProbe.class)
                    .addAsResource(new StringAsset("quarkus.fory.json.enabled=true\n"), "application.properties"));

    static {
        // a unique probe path per run keeps concurrent runs from colliding in java.io.tmpdir
        System.setProperty(PROBE_PATH_PROPERTY, java.nio.file.Path
                .of(System.getProperty("java.io.tmpdir"), "fory-json-endpoint-score-" + UUID.randomUUID() + ".txt")
                .toString());
    }

    private static java.nio.file.Path probeFile() {
        return java.nio.file.Path.of(System.getProperty(PROBE_PATH_PROPERTY));
    }

    @Path("/hello")
    public static class HelloResource {

        @GET
        @Produces(MediaType.APPLICATION_JSON)
        public String hello() {
            return "hello";
        }

        @GET
        @Path("/vendor")
        @Produces(VENDOR_JSON)
        public String vendorJson() {
            // The built-in String writer returns the pre-serialized JSON as-is.
            // Fory would instead serialize the String into a quoted JSON string.
            return VENDOR_BODY;
        }
    }

    @ApplicationScoped
    public static class ScoreProbe {

        static java.nio.file.Path probeFile() {
            return java.nio.file.Path.of(System.getProperty(ForyJsonEndpointScoreTest.PROBE_PATH_PROPERTY));
        }

        void onStart(@Observes StartupEvent ev) throws IOException {
            List<String> lines = new ArrayList<>();
            ScoreSystem.EndpointScores scores = ScoreSystem.latestScores;
            if (scores == null) {
                lines.add("NO_SCORES");
            } else {
                for (ScoreSystem.EndpointScore endpoint : scores.endpoints) {
                    if (!endpoint.className.contains("ForyJsonEndpointScoreTest")
                            || !endpoint.produces.contains(MediaType.APPLICATION_JSON_TYPE)) {
                        continue;
                    }
                    for (ScoreSystem.Diagnostic diagnostic : endpoint.diagnostics
                            .getOrDefault(ScoreSystem.Category.Writer, List.of())) {
                        lines.add(diagnostic.message);
                    }
                }
            }
            // publish the probe only once fully written: the test waits for the target file to
            // exist, so a partially written file must never be visible under the target name
            java.nio.file.Path target = probeFile();
            java.nio.file.Path staging = target.resolveSibling(target.getFileName() + ".staging");
            Files.write(staging, lines, StandardCharsets.UTF_8);
            Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Test
    public void jsonWriterIsTheSingleWriterSetAtBuildTime() throws Exception {
        List<String> writerDiagnostics = readProbeLines();

        assertTrue(
                writerDiagnostics
                        .contains("Single writer set at build time: io.quarkiverse.fory.ReactiveForyJsonSerializer"),
                "expected the ReactiveForyJsonSerializer single-writer diagnostic, got: " + writerDiagnostics);
        assertTrue(
                writerDiagnostics.stream().noneMatch(d -> d.startsWith("Multiple writers set at build time")),
                "unexpected writer diagnostics: " + writerDiagnostics);

        HttpURLConnection connection = (HttpURLConnection) new URL("http://localhost:8080/hello").openConnection();
        assertEquals(200, connection.getResponseCode());
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            assertEquals("\"hello\"", reader.readLine());
        } finally {
            connection.disconnect();
        }
    }

    @Test
    public void vendorJsonFallsBackToTheStringWriter() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://localhost:8080/hello/vendor").openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("Accept", VENDOR_JSON);
        try {
            assertEquals(200, connection.getResponseCode());
            MediaType contentType = MediaType.valueOf(connection.getContentType());
            assertEquals(VENDOR_JSON, contentType.getType() + "/" + contentType.getSubtype());
            try (var body = connection.getInputStream()) {
                assertEquals(VENDOR_BODY, new String(body.readAllBytes(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static List<String> readProbeLines() throws IOException, InterruptedException {
        java.nio.file.Path probeFile = probeFile();
        for (int i = 0; i < 50 && !Files.exists(probeFile); i++) {
            Thread.sleep(200);
        }
        assertTrue(Files.exists(probeFile), "startup observer did not write the probe file");
        return Files.readAllLines(probeFile, StandardCharsets.UTF_8);
    }
}
