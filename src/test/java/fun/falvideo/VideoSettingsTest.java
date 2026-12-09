package fun.falvideo;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VideoSettingsTest {

    @Test
    void settingsKeepTheirTypes() {
        Map<String, Object> input = new LinkedHashMap<>();

        VideoSettings.put(input, "duration=5");
        VideoSettings.put(input, "aspect_ratio=9:16");
        VideoSettings.put(input, "enable_safety_checker=true");
        VideoSettings.put(input, "guidance_scale=3.5");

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

        Map<String, Object> input = VideoSettings.fromForm(" a red fox ", form, "");

        assertEquals(List.of("duration", "prompt"), List.copyOf(input.keySet()));
        assertEquals(8L, input.get("duration"));
        assertEquals("a red fox", input.get("prompt"));
    }

    @Test
    void otherSettingsAreReadOnePerLineAndWinOverTheBoxes() {
        Map<String, Object> input = VideoSettings.fromForm("a red fox", Map.of("duration", "5"),
                "duration = 10\n\nenable_safety_checker=false\n");

        assertEquals(10L, input.get("duration"));
        assertEquals(false, input.get("enable_safety_checker"));
    }

    @Test
    void aLineThatIsNotNameEqualsValueIsRefusedWithItsText() {
        FalException failure = assertThrows(FalException.class,
                () -> VideoSettings.fromForm("a red fox", Map.of(), "make it pretty"));

        assertTrue(failure.getMessage().contains("make it pretty"), failure.getMessage());
    }

    @Test
    void onlyTheDefaultModelGetsDefaults() {
        assertEquals(5, VideoSettings.defaultsFor(VideoSettings.DEFAULT_MODEL).get("duration"));
        assertFalse(VideoSettings.defaultsFor("fal-ai/pixverse/v6/text-to-video").containsKey("duration"));
    }
}
