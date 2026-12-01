package local.craftmcp.morph;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

/**
 * Replaces the morphed player's own skin with a mob-themed skin, so their first-person arm, inventory
 * preview and tab-list head show the mob instead of their normal player skin.
 *
 * <p>The vanilla client only accepts skins hosted by Mojang with a Mojang signature, so the skins are
 * pre-signed {@code textures} properties read from {@code skins.yml} (bundled in the jar and/or in the
 * plugin data folder, which wins). {@code tools/MobSkinTool.java} creates that file. Paper's
 * {@link Player#setPlayerProfile} re-sends the player-info entry and a same-dimension respawn to the
 * player's own client, which is what makes the new skin show up in first person.
 */
final class MobSkins {
    private static final String TEXTURES = "textures";

    private final MobMorphPlugin plugin;
    private final Map<String, ProfileProperty> skins = new HashMap<>();
    /** The player's real textures property (value may be null if they had none), kept while morphed. */
    private final Map<UUID, ProfileProperty> originals = new HashMap<>();
    /** Players whose real skin must come back once they respawn (a refresh is not sent while dead). */
    private final Set<UUID> restoreOnRespawn = new HashSet<>();

    MobSkins(MobMorphPlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        skins.clear();
        InputStream bundled = plugin.getResource("skins.yml");
        if (bundled != null) {
            read(YamlConfiguration.loadConfiguration(new InputStreamReader(bundled, StandardCharsets.UTF_8)));
        }
        File local = new File(plugin.getDataFolder(), "skins.yml");
        if (local.isFile()) read(YamlConfiguration.loadConfiguration(local));
        plugin.getLogger().info(skins.isEmpty()
                ? "No mob skins found (skins.yml); first-person arms keep the player skin. See tools/MobSkinTool.java."
                : "Loaded " + skins.size() + " signed mob skins for first-person view.");
    }

    private void read(YamlConfiguration yaml) {
        for (String mob : yaml.getKeys(false)) {
            ConfigurationSection section = yaml.getConfigurationSection(mob);
            if (section == null) continue;
            String value = section.getString("value");
            String signature = section.getString("signature");
            if (value == null || value.isBlank() || signature == null || signature.isBlank()) continue;
            skins.put(mob.toLowerCase(Locale.ROOT), new ProfileProperty(TEXTURES, value, signature));
        }
    }

    int count() {
        return skins.size();
    }

    boolean has(EntityType type) {
        return skins.containsKey(type.name().toLowerCase(Locale.ROOT));
    }

    /**
     * Shows the player the skin of {@code type}. Without a skin for that mob, any earlier mob skin is
     * removed again so the player never keeps the previous mob's arms.
     */
    void apply(Player player, EntityType type) {
        ProfileProperty skin = skins.get(type.name().toLowerCase(Locale.ROOT));
        if (skin == null) {
            restore(player);
            return;
        }
        restoreOnRespawn.remove(player.getUniqueId());
        PlayerProfile profile = player.getPlayerProfile();
        if (!originals.containsKey(player.getUniqueId())) originals.put(player.getUniqueId(), current(profile));
        setTextures(player, profile, skin);
    }

    /** Gives the player their real skin back. Deferred until respawn while the player is dead. */
    void restore(Player player) {
        UUID id = player.getUniqueId();
        if (!originals.containsKey(id)) return;
        if (player.isDead()) {
            restoreOnRespawn.add(id);
            return;
        }
        restoreOnRespawn.remove(id);
        ProfileProperty original = originals.remove(id);
        setTextures(player, player.getPlayerProfile(), original);
    }

    /** Called one tick after a respawn. */
    void onRespawn(Player player) {
        if (restoreOnRespawn.contains(player.getUniqueId()) && player.isOnline()) restore(player);
    }

    /** The player left: their next login fetches the real skin from Mojang anyway. */
    void forget(UUID playerId) {
        originals.remove(playerId);
        restoreOnRespawn.remove(playerId);
    }

    private static ProfileProperty current(PlayerProfile profile) {
        for (ProfileProperty property : profile.getProperties()) {
            if (property.getName().equals(TEXTURES)) return property;
        }
        return null;
    }

    private static void setTextures(Player player, PlayerProfile profile, ProfileProperty textures) {
        profile.removeProperty(TEXTURES);
        if (textures != null) profile.setProperty(textures);
        player.setPlayerProfile(profile);
    }
}
