package fun.falvideo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class GenerateVideo {

    public static void main(String[] args) {
        try {
            run(args);
        } catch (FalException e) {
            System.err.println("\n" + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String[] args) {
        String model = envOr("FAL_MODEL", VideoSettings.DEFAULT_MODEL);
        Map<String, Object> input = VideoSettings.defaultsFor(model);
        List<String> promptWords = new ArrayList<>();
        for (String arg : args) {
            if (arg.startsWith("--set=")) {
                VideoSettings.put(input, arg.substring("--set=".length()));
            } else {
                promptWords.add(arg);
            }
        }
        if (promptWords.isEmpty()) {
            throw new FalException("""
                    Usage: ./generate "a red fox running through snow" [--set=name=value ...]

                    Example: ./generate "a red fox running through snow" --set=duration=5 --set=aspect_ratio=9:16
                    Change the model with FAL_MODEL, for example:
                      FAL_MODEL=fal-ai/pixverse/v6/text-to-video ./generate "a red fox running through snow\"""");
        }
        String apiKey = System.getenv("FAL_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new FalException("FAL_KEY is not set. Run this first, in the same terminal window:\n"
                    + "  export FAL_KEY=\"your-key-here\"");
        }
        input.put("prompt", String.join(" ", promptWords));

        System.out.println("Model:  " + model);
        System.out.println("Input:  " + input);
        VideoGenerator.Video video = new VideoGenerator(apiKey, Path.of("videos")).generate(model, input, System.out::println);
        System.out.println("Done!");
        System.out.println("Saved:  " + video.file());
        System.out.println("URL:    " + video.url());
    }

    private static String envOr(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
