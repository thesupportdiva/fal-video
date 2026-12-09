package fun.falvideo;

import java.util.LinkedHashMap;
import java.util.Map;

public final class InputSettings {

    private InputSettings() {}

    public static Map<String, Object> fromForm(String prompt, Map<String, String> namedFields, String extraLines) {
        Map<String, Object> input = new LinkedHashMap<>();
        namedFields.forEach((name, value) -> {
            if (value != null && !value.isBlank()) {
                input.put(name, typed(value.trim()));
            }
        });
        if (extraLines != null) {
            extraLines.lines().map(String::trim).filter(line -> !line.isEmpty())
                    .forEach(line -> put(input, line));
        }
        input.put("prompt", prompt.trim());
        return input;
    }

    public static void put(Map<String, Object> input, String setting) {
        int equals = setting.indexOf('=');
        if (equals < 1) {
            throw new FalException("\"" + setting + "\" is not a setting. Write it as name=value, for example duration=5");
        }
        input.put(setting.substring(0, equals).trim(), typed(setting.substring(equals + 1).trim()));
    }

    static Object typed(String value) {
        if (value.equals("true") || value.equals("false")) {
            return Boolean.parseBoolean(value);
        }
        if (value.matches("-?\\d{1,18}")) {
            return Long.parseLong(value);
        }
        if (value.matches("-?\\d+\\.\\d+")) {
            return Double.parseDouble(value);
        }
        return value;
    }
}
