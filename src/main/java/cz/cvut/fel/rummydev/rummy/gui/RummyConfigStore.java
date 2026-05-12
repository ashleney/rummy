package cz.cvut.fel.rummydev.rummy.gui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Persists and loads user-facing application config as JSON in the user's home directory. */
public final class RummyConfigStore {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DEFAULT_DIR = ".rummy";
    private static final String DEFAULT_FILE = "config.json";
    private static final String DEFAULT_LOG_LEVEL = "INFO";

    private final Path configPath;

    /** Creates config store rooted at %USERPROFILE%/.rummy/config.json. */
    public RummyConfigStore() {
        this(Path.of(System.getProperty("user.home"), DEFAULT_DIR, DEFAULT_FILE));
    }

    /** Creates config store writing to a custom absolute path. */
    public RummyConfigStore(Path configPath) {
        this.configPath = configPath;
    }

    /** Loads config from disk, creating and saving defaults when the file is missing. */
    public AppConfig loadOrCreateDefaults(String fallbackUsername) throws IOException {
        if (!Files.exists(configPath)) {
            AppConfig defaults = AppConfig.defaults(fallbackUsername);
            save(defaults);
            return defaults;
        }

        JsonNode root = MAPPER.readTree(configPath.toFile());
        return parse(root, fallbackUsername);
    }

    /** Saves config atomically by replacing the full JSON file contents. */
    public void save(AppConfig config) throws IOException {
        Path parent = configPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        ObjectNode root = MAPPER.createObjectNode();
        root.put("username", config.username());
        root.set("lastRuleset", MAPPER.valueToTree(config.lastRuleset()));
        root.put("logLevel", config.logLevel());

        byte[] payload = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(root);
        Files.write(
                configPath,
                payload,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE
        );
    }

    public Path configPath() {
        return configPath;
    }

    private static AppConfig parse(JsonNode root, String fallbackUsername) {
        String username = fallbackUsername;
        JsonNode usernameNode = root.get("username");
        if (usernameNode != null && usernameNode.isTextual()) {
            String value = usernameNode.asText().trim();
            if (!value.isEmpty()) {
                username = value;
            }
        }

        RoomSettings lastRuleset = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null);

        JsonNode rulesetNode = root.get("lastRuleset");
        if (rulesetNode != null && rulesetNode.isObject()) {
            try {
                lastRuleset = MAPPER.treeToValue(rulesetNode, RoomSettings.class);
            } catch (IOException ignored) {
                lastRuleset = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null);
            }
        } else {
            // Backward compatibility with the older field names.
            JsonNode presetNode = root.get("lastPreset");
            if (presetNode == null) {
                presetNode = root.get("preferredPreset");
            }
            if (presetNode != null && presetNode.isTextual()) {
                try {
                    RoomSettings.RummyVariant lastPreset = RoomSettings.RummyVariant.valueOf(presetNode.asText());
                    lastRuleset = RoomSettings.forVariant(lastPreset, 1, (Integer) null);
                } catch (IllegalArgumentException ignored) {
                    lastRuleset = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null);
                }
            }
        }

        String logLevel = DEFAULT_LOG_LEVEL;
        JsonNode logLevelNode = root.get("logLevel");
        if (logLevelNode != null && logLevelNode.isTextual()) {
            String value = logLevelNode.asText().trim();
            if (!value.isEmpty()) {
                logLevel = value.toUpperCase();
            }
        }

        return new AppConfig(username, lastRuleset, logLevel);
    }

    public record AppConfig(String username, RoomSettings lastRuleset, String logLevel) {
        public AppConfig {
            if (username == null || username.trim().isEmpty()) {
                throw new IllegalArgumentException("username must not be blank");
            }
            if (lastRuleset == null) {
                lastRuleset = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null);
            }
            if (logLevel == null || logLevel.trim().isEmpty()) {
                logLevel = DEFAULT_LOG_LEVEL;
            } else {
                logLevel = logLevel.trim().toUpperCase();
            }
        }

        public static AppConfig defaults(String fallbackUsername) {
            return new AppConfig(fallbackUsername, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null), DEFAULT_LOG_LEVEL);
        }
    }
}
