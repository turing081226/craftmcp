package local.craftmcp.wildbound.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads every Wildbound YAML file. Missing files are copied from the jar, missing keys fall back to
 * the bundled defaults, and a file that fails to parse is replaced (in memory) by the bundled copy so
 * the plugin keeps running with sane values while the admin is warned.
 */
public final class ConfigManager {
    public static final String[] FILES = {
            "config.yml", "attributes.yml", "experience.yml", "proficiencies.yml", "professions.yml",
            "traits.yml", "skills.yml", "magic.yml", "quests.yml", "achievements.yml", "discoveries.yml",
            "economy.yml", "npcs.yml", "guilds.yml", "world-events.yml"
    };

    private final JavaPlugin plugin;
    private final Map<String, YamlConfiguration> files = new LinkedHashMap<>();
    private final List<String> warnings = new ArrayList<>();

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void loadAll() {
        warnings.clear();
        files.clear();
        for (String name : FILES) {
            files.put(name, loadOne(name));
        }
    }

    private YamlConfiguration loadOne(String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) plugin.saveResource(name, false);
        YamlConfiguration defaults = fromResource(name);
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            warn(name + " 파싱 실패 - 기본값으로 대체: " + e.getMessage());
            return defaults;
        }
        if (defaults != null) y.setDefaults(defaults);
        return y;
    }

    public YamlConfiguration get(String name) {
        YamlConfiguration y = files.get(name);
        if (y == null) {
            y = fromResource(name);
            if (y == null) y = new YamlConfiguration();
            files.put(name, y);
        }
        return y;
    }

    public void warn(String msg) {
        warnings.add(msg);
        if (plugin != null) plugin.getLogger().warning("[Config] " + msg);
    }

    public List<String> warnings() { return warnings; }

    /** Loads a bundled resource; usable from unit tests without a server. */
    public static YamlConfiguration fromResource(String name) {
        try (InputStream in = ConfigManager.class.getResourceAsStream("/" + name)) {
            if (in == null) return null;
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(r);
            }
        } catch (IOException e) {
            return null;
        }
    }
}
