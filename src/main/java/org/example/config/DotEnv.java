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
    /** Reads literal KEY=value settings from the required file. */
    static Map<String, String> load(Path file) {
        // A Map stores a value under a key. Both are Strings here.
        // Example: the key "DB_USERNAME" maps to the value "demo_user".
        Map<String, String> settings = new HashMap<>();

        // Files.exists() checks whether the supplied path exists.
        // This parser requires the file; Spring's loader checks first when treating .env as optional.
        if (!Files.exists(file)) {
            throw new IllegalStateException("Create .env in the working directory using .env.example before starting.");
        }

        try {
            // Read the file into a List containing one String per line, using UTF-8 text encoding.
            List<String> fileLines = Files.readAllLines(file, StandardCharsets.UTF_8);

            // Process each line separately to build the settings map.
            for (String line : fileLines) {
                // trim() removes whitespace from the beginning and end of the line.
                String trimmedLine = line.trim();

                // Blank lines and lines beginning with # do not contain settings.
                if (trimmedLine.isEmpty() || trimmedLine.startsWith("#")) {
                    // Skip the rest of this iteration and move to the next line.
                    continue;
                }

                // Split once: passwords and URLs may contain additional '=' characters.
                // indexOf() returns the first separator's position, or -1 when it is missing.
                int separatorIndex = trimmedLine.indexOf('=');
                // Position 0 would mean the setting has no name before the separator.
                if (separatorIndex < 1) {
                    throw new IllegalStateException("Use KEY=value entries in .env.");
                }

                // substring(start, end) includes start but excludes end, so this reads the key before '='.
                String settingName = trimmedLine.substring(0, separatorIndex).trim();

                // Start after the first '=' and keep the rest of the line as the value.
                String settingValue = trimmedLine.substring(separatorIndex + 1).trim();

                // Check whether both ends use the same quote character.
                // The escaped double quote in the Java string represents one literal double quote.
                boolean hasDoubleQuotes = settingValue.startsWith("\"") && settingValue.endsWith("\"");
                boolean hasSingleQuotes = settingValue.startsWith("'") && settingValue.endsWith("'");
                // At least two characters are needed for a separate opening and closing quote.
                boolean hasAtLeastTwoCharacters = settingValue.length() >= 2;

                if (hasAtLeastTwoCharacters && (hasDoubleQuotes || hasSingleQuotes)) {
                    // Remove the first and last quote while preserving the spaces between them.
                    // Example: 'demo_user' becomes demo_user.
                    settingValue = settingValue.substring(1,settingValue.length() - 1 );
                }

                // put() saves the key/value pair; a later entry with the same key replaces the earlier one.
                // Values remain literal: escapes, variable references, and inline comments are not parsed.
                settings.put(settingName, settingValue);
            }
        } catch (IOException e) {
            // Stop with a readable message if the file cannot be read, preserving the original cause.
            throw new IllegalStateException("Cannot read .env in the working directory.", e);
        }

        // Return all parsed settings to the Spring loader or archived JDBC caller.
        return settings;
    }

    /**
     * Retrieves a setting and rejects missing or whitespace-only values.
     * Validation uses trim(), but the original value is returned so quoted password spaces are preserved.
     *
     * @param settings settings read from .env
     * @param key required setting name
     * @return the original nonblank value
     * @throws IllegalStateException if the value is absent or blank
     */
    static String required(Map<String, String> settings, String key) {
        // get() looks up the value by its key and returns null if the key is absent.
        String value = settings.get(key);
        String errorMessage = "Set " + key + " in .env before starting.";

        // Check for null before calling String methods on the value.
        if (value == null) {
            throw new IllegalStateException(errorMessage);
        }

        // A value containing only whitespace is not a usable required setting.
        if (value.trim().isEmpty()) {
            throw new IllegalStateException(errorMessage);
        }

        // Return the original text rather than the trimmed version to preserve meaningful password spaces.
        return value;
    }

}
