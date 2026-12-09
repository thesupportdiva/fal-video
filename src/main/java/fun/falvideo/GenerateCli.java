package fun.falvideo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class GenerateCli {

    public static void main(String[] args) {
        try {
            run(args);
        } catch (FalException e) {
            System.err.println("\n" + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String[] args) {
        MediaType type = MediaType.VIDEO;
        List<String> settings = new ArrayList<>();
        List<String> promptWords = new ArrayList<>();
        for (String arg : args) {
            if (arg.startsWith("--type=")) {
                type = MediaType.named(arg.substring("--type=".length()));
            } else if (arg.startsWith("--set=")) {
                settings.add(arg.substring("--set=".length()));
            } else {
                promptWords.add(arg);
            }
        }
        if (promptWords.isEmpty()) {
            throw new FalException("""
                    Usage: ./generate [--type=video|image|speech] "your prompt" [--set=name=value ...]

                    Examples:
                      ./generate "a red fox running through snow" --set=duration=5 --set=aspect_ratio=9:16
                      ./generate --type=image "a red fox in the snow" --set=image_size=square_hd
                      ./generate --type=speech "Hello from fal" --set=voice=am_adam
                    Change the model with FAL_MODEL, for example:
                      FAL_MODEL=fal-ai/pixverse/v6/text-to-video ./generate "a red fox running through snow\"""");
        }
        String apiKey = System.getenv("FAL_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new FalException("FAL_KEY is not set. Run this first, in the same terminal window:\n"
                    + "  export FAL_KEY=\"your-key-here\"");
        }
        String model = envOr("FAL_MODEL", type.defaultModel());
        Map<String, Object> input = new LinkedHashMap<>(type.defaultsFor(model));
        settings.forEach(setting -> InputSettings.put(input, setting));
        input.put("prompt", String.join(" ", promptWords));

        System.out.println("Model:  " + model);
        System.out.println("Input:  " + input);
        MediaGenerator.Media media = new MediaGenerator(apiKey, Path.of("output"))
                .generate(type, model, input, System.out::println);
        System.out.println("Done!");
        System.out.println("Saved:  " + media.file());
        System.out.println("URL:    " + media.url());
    }

    private static String envOr(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
