package fun.falvideo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public enum MediaType {

    VIDEO("Video", "minimax/h3-max-turbo/text-to-video", "Movies", "mp4", "What should the video show?",
            "Describe the video, for example: a red fox running through snow",
            setting("duration", "Length in seconds (1 to 15)", "5", "3", "5", "8", "10", "15"),
            setting("resolution", "Resolution", "768P", "480P", "768P", "1080P"),
            setting("aspect_ratio", "Shape (aspect ratio)", "16:9", "21:9", "16:9", "4:3", "1:1", "3:4", "9:16"),
            setting("prompt_expansion_mode", "Prompt rewriting", "balanced", "disabled", "balanced", "quality"),
            setting("seed", "Seed (empty = random)", "")),

    IMAGE("Image", "fal-ai/flux/schnell", "Pictures", "jpg", "What should the image show?",
            "Describe the image, for example: a red fox in the snow",
            setting("image_size", "Size", "landscape_4_3",
                    "square_hd", "square", "portrait_4_3", "portrait_16_9", "landscape_4_3", "landscape_16_9"),
            setting("output_format", "File type", "jpeg", "jpeg", "png"),
            setting("num_inference_steps", "Steps (1 to 12)", "4"),
            setting("seed", "Seed (empty = random)", "")),

    SPEECH("Speech", "fal-ai/kokoro/american-english", "Music", "wav", "What should the voice say?",
            "Type the words to speak",
            voices("af_heart",
                    "af_heart", "af_alloy", "af_bella", "af_nova", "af_sky",
                    "am_adam", "am_echo", "am_liam", "am_michael", "am_onyx"),
            setting("speed", "Speed (1 = normal)", "1"));

    public record Setting(String name, String label, String defaultValue, List<String> options,
                          Map<String, String> optionNames) {

        public String shownAs(String value) {
            return optionNames.getOrDefault(value, value);
        }

        public String valueFor(String shown) {
            String wanted = shown == null ? "" : shown.trim();
            return optionNames.entrySet().stream()
                    .filter(named -> named.getValue().equalsIgnoreCase(wanted))
                    .map(Map.Entry::getKey)
                    .findFirst().orElse(wanted);
        }
    }

    private final String label;
    private final String defaultModel;
    private final String homeFolder;
    private final String fileExtension;
    private final String question;
    private final String promptHint;
    private final List<Setting> settings;

    MediaType(String label, String defaultModel, String homeFolder, String fileExtension, String question,
              String promptHint, Setting... settings) {
        this.label = label;
        this.defaultModel = defaultModel;
        this.homeFolder = homeFolder;
        this.fileExtension = fileExtension;
        this.question = question;
        this.promptHint = promptHint;
        this.settings = List.of(settings);
    }

    public Map<String, Object> defaultsFor(String model) {
        Map<String, Object> defaults = new LinkedHashMap<>();
        if (defaultModel.equals(model)) {
            for (Setting setting : settings) {
                if (!setting.defaultValue().isBlank()) {
                    defaults.put(setting.name(), InputSettings.typed(setting.defaultValue()));
                }
            }
        }
        return defaults;
    }

    public static MediaType named(String name) {
        for (MediaType type : values()) {
            if (type.label.equalsIgnoreCase(name)) {
                return type;
            }
        }
        throw new FalException("\"" + name + "\" is not something this can make. Use video, image or speech.");
    }

    public String label() {
        return label;
    }

    public String defaultModel() {
        return defaultModel;
    }

    public String homeFolder() {
        return homeFolder;
    }

    public String fileExtension() {
        return fileExtension;
    }

    public String question() {
        return question;
    }

    public String promptHint() {
        return promptHint;
    }

    public List<Setting> settings() {
        return settings;
    }

    private static Setting setting(String name, String label, String defaultValue, String... options) {
        return new Setting(name, label, defaultValue, List.of(options), Map.of());
    }

    private static Setting voices(String defaultVoice, String... voiceIds) {
        Map<String, String> names = new LinkedHashMap<>();
        for (String id : voiceIds) {
            String name = id.substring(3, 4).toUpperCase() + id.substring(4);
            names.put(id, name + (id.startsWith("af_") ? " (female)" : " (male)"));
        }
        return new Setting("voice", "Voice", defaultVoice, List.of(voiceIds), names);
    }
}
