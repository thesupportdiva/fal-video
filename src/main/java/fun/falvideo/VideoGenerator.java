package fun.falvideo;

import com.fasterxml.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.function.Consumer;

public class VideoGenerator {

    public record Video(Path file, String url, String requestId) {}

    public static final String QUEUE_URL = "https://queue.fal.run";

    private final FalQueueClient fal;
    private final Path folder;
    private final Duration pollEvery;

    public VideoGenerator(String apiKey, Path folder) {
        this(new FalQueueClient(QUEUE_URL, apiKey), folder, Duration.ofSeconds(3));
    }

    VideoGenerator(FalQueueClient fal, Path folder, Duration pollEvery) {
        this.fal = fal;
        this.folder = folder;
        this.pollEvery = pollEvery;
    }

    public Video generate(String model, Map<String, Object> input, Consumer<String> progress) {
        FalQueueClient.Submission submission = fal.submit(model, input);
        progress.accept("Request " + submission.requestId() + " submitted");
        JsonNode result = fal.waitForResult(submission, pollEvery, Duration.ofMinutes(15), progress);
        String url = FalQueueClient.videoUrl(result);
        progress.accept("Downloading the video...");
        Path file = folder.resolve(fileNameFor(String.valueOf(input.get("prompt")))).toAbsolutePath();
        fal.download(url, file);
        return new Video(file, url, submission.requestId());
    }

    static String fileNameFor(String prompt) {
        String slug = prompt.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (slug.length() > 40) {
            slug = slug.substring(0, 40).replaceAll("-$", "");
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        return stamp + "-" + (slug.isEmpty() ? "video" : slug) + ".mp4";
    }
}
