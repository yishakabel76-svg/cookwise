package cookwise.server;

import cookwise.ai.AiService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runtime configuration. Values from the optional {@code .env} file are
 * overridden by real process environment variables. The AI key never leaves
 * the server process.
 */
public final class AppConfig {
    public static final String KEY_AI_KEY = "COOKWISE_AI_KEY";
    public static final String KEY_AI_MODEL = "COOKWISE_AI_MODEL";
    public static final String KEY_PORT = "COOKWISE_PORT";
    public static final int DEFAULT_PORT = 8080;
    private static final List<String> KNOWN_KEYS = List.of(KEY_AI_KEY, KEY_AI_MODEL, KEY_PORT);

    private final String aiKey;
    private final String aiModel;
    private final int port;

    private AppConfig(String aiKey, String aiModel, int port) {
        this.aiKey = aiKey;
        this.aiModel = aiModel;
        this.port = port;
    }

    /**
     * Loads configuration from an optional {@code .env} file and an environment
     * map. Environment values take precedence when the key is present.
     */
    public static AppConfig load(Path dotEnvFile, Map<String, String> environment) throws ConfigurationException {
        Map<String, String> values = new LinkedHashMap<>();
        if (dotEnvFile != null && Files.exists(dotEnvFile)) {
            if (!Files.isRegularFile(dotEnvFile)) {
                throw new ConfigurationException("Could not read " + dotEnvFile + ": not a regular file.");
            }
            try {
                parseDotEnv(Files.readAllLines(dotEnvFile, StandardCharsets.UTF_8), values);
            } catch (IOException e) {
                throw new ConfigurationException("Could not read " + dotEnvFile + ": " + e.getMessage(), e);
            }
        }
        if (environment != null) {
            for (String key : KNOWN_KEYS) {
                String value = environment.get(key);
                if (value != null) {
                    values.put(key, value);
                }
            }
        }

        String aiKey = trimToEmpty(values.get(KEY_AI_KEY));
        String modelValue = trimToEmpty(values.get(KEY_AI_MODEL));
        String aiModel = modelValue.isEmpty() ? AiService.DEFAULT_MODEL : modelValue;

        String portValue = trimToEmpty(values.get(KEY_PORT));
        int port = DEFAULT_PORT;
        if (!portValue.isEmpty()) {
            int parsed;
            try {
                parsed = Integer.parseInt(portValue);
            } catch (NumberFormatException e) {
                throw new ConfigurationException(invalidPortMessage(portValue));
            }
            if (parsed < 1 || parsed > 65535) {
                throw new ConfigurationException(invalidPortMessage(portValue));
            }
            port = parsed;
        }
        return new AppConfig(aiKey, aiModel, port);
    }

    static void parseDotEnv(List<String> lines, Map<String, String> target) {
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("export ")) {
                line = line.substring("export ".length()).trim();
            }
            int equals = line.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            String key = line.substring(0, equals).trim();
            if (key.isEmpty()) {
                continue;
            }
            String value = line.substring(equals + 1).trim();
            if (value.length() >= 2) {
                char first = value.charAt(0);
                char last = value.charAt(value.length() - 1);
                if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                    value = value.substring(1, value.length() - 1);
                }
            }
            target.put(key, value);
        }
    }

    private static String invalidPortMessage(String value) {
        return KEY_PORT + " must be a whole number from 1 to 65535, but was \"" + value + "\".";
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /** The secret key; blank means AI is not configured. Intentionally not in {@link #toString()}. */
    public String aiKey() {
        return aiKey;
    }

    public String aiModel() {
        return aiModel;
    }

    public int port() {
        return port;
    }

    public boolean aiConfigured() {
        return !aiKey.isEmpty();
    }
}
