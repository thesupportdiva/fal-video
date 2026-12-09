package fun.falvideo;

import com.fasterxml.jackson.databind.JsonNode;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.function.Consumer;

public class MediaGenerator {

    public record Media(Path file, String url, String requestId) {}

    public static final String QUEUE_URL = "https://queue.fal.run";

    private final FalQueueClient fal;
    private final Path folder;
    private final Duration pollEvery;

    public MediaGenerator(String apiKey, Path folder) {
        this(new FalQueueClient(QUEUE_URL, apiKey), folder, Duration.ofSeconds(3));
    }

    MediaGenerator(FalQueueClient fal, Path folder, Duration pollEvery) {
        this.fal = fal;
        this.folder = folder;
        this.pollEvery = pollEvery;
    }

    public Media generate(MediaType type, String model, Map<String, Object> input, Consumer<String> progress) {
        FalQueueClient.Submission submission = fal.submit(model, input);
        progress.accept("Request " + submission.requestId() + " submitted");
        JsonNode result = fal.waitForResult(submission, pollEvery, Duration.ofMinutes(15), progress);
        String url = FalQueueClient.mediaUrl(result);
        progress.accept("Downloading the " + type.label().toLowerCase() + "...");
        String name = fileNameFor(String.valueOf(input.get("prompt")), extensionOf(url, type.fileExtension()));
        Path file = folder.resolve(name).toAbsolutePath();
        fal.download(url, file);
        return new Media(file, url, submission.requestId());
    }

    static String extensionOf(String url, String fallback) {
        String path = URI.create(url).getPath();
        int dot = path == null ? -1 : path.lastIndexOf('.');
        String extension = dot < 0 ? "" : path.substring(dot + 1).toLowerCase();
        return extension.matches("[a-z0-9]{2,4}") ? extension : fallback;
    }

    static String fileNameFor(String prompt, String extension) {
        String slug = prompt.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (slug.length() > 40) {
            slug = slug.substring(0, 40).replaceAll("-$", "");
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        return stamp + "-" + (slug.isEmpty() ? "untitled" : slug) + "." + extension;
    }
}
