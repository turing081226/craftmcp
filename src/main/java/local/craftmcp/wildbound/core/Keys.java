package local.craftmcp.wildbound.core;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Persistent data keys. */
public final class Keys {
    public static NamespacedKey NPC;
    public static NamespacedKey CUSTOM_ITEM;
    public static NamespacedKey EVENT_ENTITY;
    public static NamespacedKey PLACED;
    public static NamespacedKey SPELL_ENTITY;

    private Keys() {}

    public static void init(Plugin plugin) {
        NPC = new NamespacedKey(plugin, "npc");
        CUSTOM_ITEM = new NamespacedKey(plugin, "item");
        EVENT_ENTITY = new NamespacedKey(plugin, "event");
        PLACED = new NamespacedKey(plugin, "placed");
        SPELL_ENTITY = new NamespacedKey(plugin, "spell");
    }
}
