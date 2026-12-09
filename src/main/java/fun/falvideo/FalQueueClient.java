package fun.falvideo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

public class FalQueueClient {

    public record Submission(String requestId, String statusUrl, String responseUrl) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();
    private final String queueBaseUrl;
    private final String apiKey;

    public FalQueueClient(String queueBaseUrl, String apiKey) {
        this.queueBaseUrl = queueBaseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey;
    }

    public Submission submit(String modelId, Map<String, Object> input) {
        JsonNode body = send(HttpRequest.newBuilder(URI.create(queueBaseUrl + "/" + modelId))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(toJson(input))));
        return new Submission(
                requiredText(body, "request_id"),
                requiredText(body, "status_url"),
                requiredText(body, "response_url"));
    }

    public JsonNode waitForResult(Submission submission, Duration pollEvery, Duration giveUpAfter,
                                  Consumer<String> progress) {
        long deadline = System.nanoTime() + giveUpAfter.toNanos();
        String lastReported = null;
        while (true) {
            JsonNode status = send(HttpRequest.newBuilder(URI.create(submission.statusUrl())).GET());
            String state = status.path("status").asText("UNKNOWN");
            if (status.hasNonNull("error")) {
                throw new FalException("fal reported a failure: " + status.get("error").asText()
                        + describeErrorType(status));
            }
            if ("COMPLETED".equals(state)) {
                return send(HttpRequest.newBuilder(URI.create(submission.responseUrl())).GET());
            }
            String report = describe(state, status);
            if (!report.equals(lastReported)) {
                progress.accept(report);
                lastReported = report;
            }
            if (System.nanoTime() > deadline) {
                throw new FalException("Gave up after " + giveUpAfter.toMinutes()
                        + " minutes. The request may still finish: " + submission.statusUrl());
            }
            sleep(pollEvery);
        }
    }

    public static String mediaUrl(JsonNode result) {
        JsonNode[] places = {
                result.path("video").path("url"),
                result.path("videos").path(0).path("url"),
                result.path("images").path(0).path("url"),
                result.path("image").path("url"),
                result.path("audio").path("url"),
                result.path("audio_url").path("url"),
                result.path("audio_url"),
        };
        for (JsonNode place : places) {
            if (place.isTextual() && !place.asText().isBlank()) {
                return place.asText();
            }
        }
        throw new FalException("The result has no video, image or audio link. Full result: " + result);
    }

    public void download(String url, Path target) {
        try {
            Files.createDirectories(target.toAbsolutePath().getParent());
            HttpResponse<Path> response = http.send(
                    HttpRequest.newBuilder(URI.create(url)).GET().build(),
                    HttpResponse.BodyHandlers.ofFile(target));
            if (response.statusCode() / 100 != 2) {
                Files.deleteIfExists(target);
                throw new FalException("Downloading the result failed with HTTP " + response.statusCode());
            }
        } catch (IOException e) {
            throw new FalException("Could not download the result: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalException("Interrupted while downloading the result");
        }
    }

    private JsonNode send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = http.send(
                    request.header("Authorization", "Key " + apiKey)
                            .timeout(Duration.ofSeconds(60))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new FalException("fal answered HTTP " + response.statusCode() + ": " + response.body());
            }
            return JSON.readTree(response.body());
        } catch (IOException e) {
            throw new FalException("Could not reach fal: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalException("Interrupted while talking to fal");
        }
    }

    private static String describe(String state, JsonNode status) {
        if ("IN_QUEUE".equals(state) && status.has("queue_position")) {
            return "In queue, position " + status.get("queue_position").asInt();
        }
        if ("IN_PROGRESS".equals(state)) {
            return "Generating...";
        }
        return "Status: " + state;
    }

    private static String describeErrorType(JsonNode status) {
        return status.hasNonNull("error_type") ? " (" + status.get("error_type").asText() + ")" : "";
    }

    private static String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual()) {
            throw new FalException("fal's reply had no \"" + field + "\". Full reply: " + node);
        }
        return value.asText();
    }

    private static String toJson(Map<String, Object> input) {
        try {
            return JSON.writeValueAsString(input);
        } catch (IOException e) {
            throw new FalException("Could not build the request: " + e.getMessage());
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalException("Interrupted while waiting for the result");
        }
    }
}
