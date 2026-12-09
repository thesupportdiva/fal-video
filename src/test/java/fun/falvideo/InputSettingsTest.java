package fun.falvideo;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputSettingsTest {

    @Test
    void settingsKeepTheirTypes() {
        Map<String, Object> input = new LinkedHashMap<>();

        InputSettings.put(input, "duration=5");
        InputSettings.put(input, "aspect_ratio=9:16");
        InputSettings.put(input, "enable_safety_checker=true");
        InputSettings.put(input, "guidance_scale=3.5");

        assertEquals(5L, input.get("duration"));
        assertEquals("9:16", input.get("aspect_ratio"));
        assertEquals(true, input.get("enable_safety_checker"));
        assertEquals(3.5, input.get("guidance_scale"));
    }

    @Test
    void anEmptyBoxOnTheFormLeavesThatSettingOut() {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("duration", "8");
        form.put("resolution", "  ");
        form.put("seed", "");

        Map<String, Object> input = InputSettings.fromForm(" a red fox ", form, "");

        assertEquals(List.of("duration", "prompt"), List.copyOf(input.keySet()));
        assertEquals(8L, input.get("duration"));
        assertEquals("a red fox", input.get("prompt"));
    }

    @Test
    void otherSettingsAreReadOnePerLineAndWinOverTheBoxes() {
        Map<String, Object> input = InputSettings.fromForm("a red fox", Map.of("duration", "5"),
                "duration = 10\n\nenable_safety_checker=false\n");

        assertEquals(10L, input.get("duration"));
        assertEquals(false, input.get("enable_safety_checker"));
    }

    @Test
    void aLineThatIsNotNameEqualsValueIsRefusedWithItsText() {
        FalException failure = assertThrows(FalException.class,
                () -> InputSettings.fromForm("a red fox", Map.of(), "make it pretty"));

        assertTrue(failure.getMessage().contains("make it pretty"), failure.getMessage());
    }

    @Test
    void onlyTheDefaultModelGetsDefaults() {
        assertEquals(5L, MediaType.VIDEO.defaultsFor(MediaType.VIDEO.defaultModel()).get("duration"));
        assertFalse(MediaType.VIDEO.defaultsFor("fal-ai/pixverse/v6/text-to-video").containsKey("duration"));
    }

    @Test
    void eachMediaTypeSendsItsOwnDefaultsAndLeavesOutEmptyOnes() {
        Map<String, Object> image = MediaType.IMAGE.defaultsFor(MediaType.IMAGE.defaultModel());
        Map<String, Object> speech = MediaType.SPEECH.defaultsFor(MediaType.SPEECH.defaultModel());

        assertEquals("landscape_4_3", image.get("image_size"));
        assertFalse(image.containsKey("seed"));
        assertEquals("af_heart", speech.get("voice"));
        assertEquals(1L, speech.get("speed"));
    }

    @Test
    void aMediaTypeIsFoundByNameWhateverTheCase() {
        assertEquals(MediaType.SPEECH, MediaType.named("Speech"));
        assertThrows(FalException.class, () -> MediaType.named("hologram"));
    }

    @Test
    void voicesAreShownByNameAndSentToFalByTheirCode() {
        MediaType.Setting voice = MediaType.SPEECH.settings().get(0);

        assertEquals("Heart (female)", voice.shownAs("af_heart"));
        assertEquals("Adam (male)", voice.shownAs("am_adam"));
        assertEquals("am_adam", voice.valueFor("Adam (male)"));
        assertEquals("bf_emma", voice.valueFor(" bf_emma "));
        assertEquals("af_heart", MediaType.SPEECH.defaultsFor(MediaType.SPEECH.defaultModel()).get("voice"));
    }
}
