package org.example.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads local settings for Spring's environment and archived JDBC scripts.
 * This package-private helper reads only the supplied local file, using JDK APIs.
 */
final class DotEnv {
    /** Reads literal KEY=value settings from the required file. */
    static Map<String, String> load(Path file) {
        // A Map stores a value under a key. Both are Strings here.
        // Fake example: key "DB_USERNAME" maps to value "demo_user".
        Map<String, String> settings = new HashMap<>();

        // Files.exists() is a static JDK method returning true when this path exists.
        // Callers requesting a specific file require it to exist; Spring's loader checks first.
        if (!Files.exists(file)) {
            throw new IllegalStateException("Create .env in the working directory using .env.example before starting.");
        }

        try {
            // Read the file's text into a List, with one String for each line.
            // UTF_8 specifies how the file's bytes should be decoded into text.
            List<String> fileLines = Files.readAllLines(file, StandardCharsets.UTF_8);

            // Repeat the following work for each line in that list.
            for (String line : fileLines) {
                // trim() removes whitespace from the beginning and end of this line.
                String trimmedLine = line.trim();

                // Empty lines and lines beginning with # do not contain settings.
                if (trimmedLine.isEmpty() || trimmedLine.startsWith("#")) {
                    // continue skips the rest of this iteration and moves to the next line.
                    continue;
                }

                // indexOf() returns the position of the FIRST '=' character, or -1 if absent.
                // A position of 0 would mean the line starts with '=' and has no setting name.
                int separatorIndex = trimmedLine.indexOf('=');
                if (separatorIndex < 1) {
                    throw new IllegalStateException("Use KEY=value entries in .env.");
                }

                // substring(start, end) includes start but stops BEFORE end.
                // Fake example: "DB_USERNAME=demo_user" gives the key "DB_USERNAME".
                String settingName = trimmedLine.substring(0, separatorIndex).trim();

                // Start one position AFTER '=' and take the rest of the line as the value.
                // The same example gives "demo_user". Any additional '=' characters stay here.
                String settingValue = trimmedLine.substring(separatorIndex + 1).trim();

                // "\"" represents one double-quote character in a Java String literal.
                // Check each possible pair separately to make the condition easier to read.
                boolean hasDoubleQuotes = settingValue.startsWith("\"") && settingValue.endsWith("\"");
                boolean hasSingleQuotes = settingValue.startsWith("'") && settingValue.endsWith("'");
                boolean hasAtLeastTwoCharacters = settingValue.length() >= 2;

                if (hasAtLeastTwoCharacters && (hasDoubleQuotes || hasSingleQuotes)) {
                    // Skip the first and last quote, keeping the characters between them.
                    // Fake example: 'demo_user' becomes demo_user. Quoted spaces are preserved.

                    settingValue = settingValue.substring(1,settingValue.length() - 1 );
                }

                // put(key, value) saves this pair in the map for later lookup.
                // A repeated key replaces its earlier value, so the last file entry wins.
                // Values are kept literally: escapes, variables, and inline comments are not parsed.
                settings.put(settingName, settingValue);
            }
        } catch (IOException e) {
            // A failed file read comes here. Stop startup with a readable error and its cause.
            throw new IllegalStateException("Cannot read .env in the working directory.", e);
        }

        return settings;
    }

    /**
     * Retrieves a setting and rejects missing or whitespace-only values.
     * Validation uses trim(), but the original value is returned so meaningful
     * spaces in quoted values are preserved.
     *
     * @param settings settings read from .env
     * @param key required setting name
     * @return the original nonblank value
     * @throws IllegalStateException if the value is absent or blank
     */
    static String required(Map<String, String> settings, String key) {
        // get(key) looks up a value by name. It returns null when no value is available.
        String value = settings.get(key);
        String errorMessage = "Set " + key + " in .env before starting.";

        // Check for null before calling String methods on the value.
        if (value == null) {
            throw new IllegalStateException(errorMessage);
        }

        // After removing surrounding whitespace, an empty String means no usable value was supplied.
        if (value.trim().isEmpty()) {
            throw new IllegalStateException(errorMessage);
        }

        // Return the original text, preserving meaningful spaces in the supplied value.
        return value;
    }

}
