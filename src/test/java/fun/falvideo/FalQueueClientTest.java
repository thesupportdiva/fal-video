package fun.falvideo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FalQueueClientTest {

    private static final String MODEL = "minimax/h3-max-turbo/text-to-video";

    private HttpServer fakeFal;
    private String baseUrl;
    private final List<String> authHeaders = new ArrayList<>();
    private final List<String> submittedBodies = new ArrayList<>();
    private final AtomicInteger statusChecks = new AtomicInteger();

    @BeforeEach
    void startFakeFal() throws IOException {
        fakeFal = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        baseUrl = "http://127.0.0.1:" + fakeFal.getAddress().getPort();
        fakeFal.start();
    }

    @AfterEach
    void stopFakeFal() {
        fakeFal.stop(0);
    }

    @Test
    void submitsThenPollsThenFetchesTheVideo(@TempDir Path folder) throws IOException {
        serveAHealthyQueue();
        FalQueueClient fal = new FalQueueClient(baseUrl, "id:secret");
        List<String> progress = new ArrayList<>();

        FalQueueClient.Submission submission = fal.submit(MODEL, Map.of("prompt", "a red fox", "duration", 5));
        JsonNode result = fal.waitForResult(submission, Duration.ofMillis(5), Duration.ofSeconds(10), progress::add);
        Path file = folder.resolve("videos").resolve("fox.mp4");
        fal.download(FalQueueClient.mediaUrl(result), file);

        assertEquals("req-1", submission.requestId());
        assertTrue(submittedBodies.get(0).contains("\"prompt\":\"a red fox\""), submittedBodies.get(0));
        assertTrue(submittedBodies.get(0).contains("\"duration\":5"), submittedBodies.get(0));
        assertTrue(authHeaders.stream().allMatch("Key id:secret"::equals), authHeaders.toString());
        assertEquals(List.of("In queue, position 2", "Generating..."), progress);
        assertEquals("pretend video bytes", Files.readString(file));
    }

    @Test
    void usesTheStatusUrlFalReturnsRatherThanBuildingOneFromTheModelId() {
        serveAHealthyQueue();
        FalQueueClient fal = new FalQueueClient(baseUrl, "id:secret");

        FalQueueClient.Submission submission = fal.submit(MODEL, Map.of("prompt", "a red fox"));

        assertEquals(baseUrl + "/minimax/h3-max-turbo/requests/req-1/status", submission.statusUrl());
    }

    @Test
    void anErrorReplyFromFalIsShownWithItsStatusAndBody() {
        respond("/" + MODEL, 403, "{\"detail\":\"User is locked. Reason: Exhausted balance.\"}");
        FalQueueClient fal = new FalQueueClient(baseUrl, "id:secret");

        FalException failure = assertThrows(FalException.class,
                () -> fal.submit(MODEL, Map.of("prompt", "a red fox")));

        assertTrue(failure.getMessage().contains("403"), failure.getMessage());
        assertTrue(failure.getMessage().contains("Exhausted balance"), failure.getMessage());
    }

    @Test
    void aRequestThatFailsOnFalsSideStopsThePolling() {
        respond("/" + MODEL, 200, submitReply());
        respond("/minimax/h3-max-turbo/requests/req-1/status", 200,
                "{\"status\":\"COMPLETED\",\"error\":\"Prompt was rejected\",\"error_type\":\"content_policy\"}");
        FalQueueClient fal = new FalQueueClient(baseUrl, "id:secret");
        FalQueueClient.Submission submission = fal.submit(MODEL, Map.of("prompt", "a red fox"));

        FalException failure = assertThrows(FalException.class,
                () -> fal.waitForResult(submission, Duration.ofMillis(5), Duration.ofSeconds(10), line -> {}));

        assertTrue(failure.getMessage().contains("Prompt was rejected"), failure.getMessage());
        assertTrue(failure.getMessage().contains("content_policy"), failure.getMessage());
    }

    @Test
    void generatorSavesTheVideoUnderANameMadeFromThePrompt(@TempDir Path folder) throws IOException {
        serveAHealthyQueue();
        MediaGenerator generator = new MediaGenerator(new FalQueueClient(baseUrl, "id:secret"), folder,
                Duration.ofMillis(5));

        MediaGenerator.Media media = generator.generate(MediaType.VIDEO, MODEL,
                Map.of("prompt", "A red fox, running!"), line -> {});

        assertTrue(media.file().getFileName().toString().endsWith("-a-red-fox-running.mp4"), media.file().toString());
        assertEquals("pretend video bytes", Files.readString(media.file()));
        assertEquals(baseUrl + "/files/fox.mp4", media.url());
    }

    @Test
    void theResultLinkIsFoundForImagesAndSpeechToo() throws IOException {
        ObjectMapper json = new ObjectMapper();

        assertEquals("https://x/fox.jpg", FalQueueClient.mediaUrl(json.readTree(
                "{\"images\":[{\"url\":\"https://x/fox.jpg\",\"content_type\":\"image/jpeg\"}],\"seed\":1}")));
        assertEquals("https://x/hello.wav", FalQueueClient.mediaUrl(json.readTree(
                "{\"audio\":{\"url\":\"https://x/hello.wav\"}}")));
        assertThrows(FalException.class, () -> FalQueueClient.mediaUrl(json.readTree("{\"seed\":1}")));
    }

    @Test
    void theSavedFileTakesItsEndingFromTheLinkOrFallsBackToTheMediaType() {
        assertEquals("png", MediaGenerator.extensionOf("https://x/files/fox.PNG", "jpg"));
        assertEquals("wav", MediaGenerator.extensionOf("https://x/files/abc123", "wav"));
        assertEquals("mp4", MediaGenerator.extensionOf("https://x/files/a.b/clip-without-ending", "mp4"));
    }

    private void serveAHealthyQueue() {
        respond("/" + MODEL, 200, submitReply());
        fakeFal.createContext("/minimax/h3-max-turbo/requests/req-1/status", exchange -> {
            authHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            int check = statusChecks.incrementAndGet();
            String body = check == 1 ? "{\"status\":\"IN_QUEUE\",\"queue_position\":2}"
                    : check == 2 ? "{\"status\":\"IN_PROGRESS\",\"logs\":[]}"
                    : "{\"status\":\"COMPLETED\",\"logs\":[],\"metrics\":{\"inference_time\":3.4}}";
            reply(exchange, 200, body);
        });
        respond("/minimax/h3-max-turbo/requests/req-1", 200,
                "{\"video\":{\"url\":\"" + baseUrl + "/files/fox.mp4\",\"content_type\":\"video/mp4\"}}");
        fakeFal.createContext("/files/fox.mp4", exchange -> reply(exchange, 200, "pretend video bytes"));
    }

    private String submitReply() {
        String requestUrl = baseUrl + "/minimax/h3-max-turbo/requests/req-1";
        return "{\"request_id\":\"req-1\",\"response_url\":\"" + requestUrl + "\",\"status_url\":\""
                + requestUrl + "/status\",\"cancel_url\":\"" + requestUrl + "/cancel\",\"queue_position\":0}";
    }

    private void respond(String path, int status, String body) {
        fakeFal.createContext(path, exchange -> {
            authHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            if ("POST".equals(exchange.getRequestMethod())) {
                submittedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            }
            reply(exchange, status, body);
        });
    }

    private void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
