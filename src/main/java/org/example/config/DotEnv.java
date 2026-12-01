package org.example.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads literal KEY=value entries for Spring and archived JDBC scripts. Matching quotes are removed;
 * variable expansion and inline comments are unsupported. The Spring loader handles file optionality
 * and precedence over these local values.
 */
final class DotEnv {
    static Map<String, String> load(Path file) {

        Map<String, String> settings = new HashMap<>();

        if (!Files.exists(file)) {
            throw new IllegalStateException("Create .env in the working directory using .env.example before starting.");
        }

        try {

            List<String> fileLines = Files.readAllLines(file, StandardCharsets.UTF_8);

            for (String line : fileLines) {

                String trimmedLine = line.trim();

                if (trimmedLine.isEmpty() || trimmedLine.startsWith("#")) {

                    continue;
                }

                // Split once: passwords and URLs may contain additional '=' characters.
                int separatorIndex = trimmedLine.indexOf('=');
                if (separatorIndex < 1) {
                    throw new IllegalStateException("Use KEY=value entries in .env.");
                }

                String settingName = trimmedLine.substring(0, separatorIndex).trim();

                String settingValue = trimmedLine.substring(separatorIndex + 1).trim();

                boolean hasDoubleQuotes = settingValue.startsWith("\"") && settingValue.endsWith("\"");
                boolean hasSingleQuotes = settingValue.startsWith("'") && settingValue.endsWith("'");
                boolean hasAtLeastTwoCharacters = settingValue.length() >= 2;

                if (hasAtLeastTwoCharacters && (hasDoubleQuotes || hasSingleQuotes)) {

                    // Preserve spaces inside matching quotes.
                    settingValue = settingValue.substring(1,settingValue.length() - 1 );
                }

                settings.put(settingName, settingValue);
            }
        } catch (IOException e) {

            throw new IllegalStateException("Cannot read .env in the working directory.", e);
        }

        return settings;
    }

    /**
     * Rejects blank settings but returns the original value so quoted password spaces are preserved.
     */
    static String required(Map<String, String> settings, String key) {

        String value = settings.get(key);
        String errorMessage = "Set " + key + " in .env before starting.";

        if (value == null) {
            throw new IllegalStateException(errorMessage);
        }

        if (value.trim().isEmpty()) {
            throw new IllegalStateException(errorMessage);
        }

        return value;
    }

}
