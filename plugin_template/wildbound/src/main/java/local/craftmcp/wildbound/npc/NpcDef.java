package local.craftmcp.wildbound.npc;

import local.craftmcp.wildbound.common.Requirements;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** NPC definition from npcs.yml: role, dialogue, shop, services and teachable abilities. */
public final class NpcDef {
    public enum Role { MERCHANT, BLACKSMITH, EXPLORER, BOUNTY_HUNTER, HERBALIST, COLLECTOR, INNKEEPER, GUILDMASTER, BANKER, CARAVAN, LOST_EXPLORER }

    public record ShopEntry(String item, int amount, long price, int dailyLimit, Requirements requires) {}

    public record Teach(String kind, String id, long gold, Requirements requires) {}

    public String id, name, title, villagerProfession, villagerType, entity;
    public Role role;
    public final Map<String, List<String>> dialogue = new LinkedHashMap<>();
    public final Map<String, String> professionLines = new LinkedHashMap<>();
    public final List<String> rumors = new ArrayList<>();
    public final List<ShopEntry> sells = new ArrayList<>();
    public final List<ShopEntry> buys = new ArrayList<>();
    public final List<String> services = new ArrayList<>();
    public final List<Teach> teaches = new ArrayList<>();
    public long treasury = 5000;
    public final Map<String, Double> servicePrices = new LinkedHashMap<>();

    public static NpcDef parse(String id, ConfigurationSection s) {
        NpcDef d = new NpcDef();
        d.id = id.toLowerCase(Locale.ROOT);
        d.name = s.getString("name", id);
        d.title = s.getString("title", "");
        try {
            d.role = Role.valueOf(s.getString("role", "MERCHANT").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            d.role = Role.MERCHANT;
        }
        d.villagerProfession = s.getString("villager-profession", "NONE");
        d.villagerType = s.getString("villager-type", "PLAINS");
        d.entity = s.getString("entity", "VILLAGER");
        ConfigurationSection dl = s.getConfigurationSection("dialogue");
        if (dl != null) for (String k : dl.getKeys(false)) d.dialogue.put(k.toUpperCase(Locale.ROOT), dl.getStringList(k));
        ConfigurationSection pl = s.getConfigurationSection("profession-lines");
        if (pl != null) for (String k : pl.getKeys(false)) d.professionLines.put(k.toLowerCase(Locale.ROOT), pl.getString(k));
        d.rumors.addAll(s.getStringList("rumors"));
        d.sells.addAll(entries(s.getMapList("shop.sells")));
        d.buys.addAll(entries(s.getMapList("shop.buys")));
        d.treasury = s.getLong("shop.treasury", 5000);
        d.services.addAll(s.getStringList("services"));
        ConfigurationSection sp = s.getConfigurationSection("service-prices");
        if (sp != null) for (String k : sp.getKeys(false)) d.servicePrices.put(k, sp.getDouble(k));
        for (Map<?, ?> m : s.getMapList("teaches")) {
            Object kind = m.get("kind"), tid = m.get("id"), gold = m.get("gold");
            if (kind == null || tid == null) continue;
            Requirements req = new Requirements();
            Object r = m.get("min-level");
            if (r instanceof Number n) req.level = n.intValue();
            d.teaches.add(new Teach(String.valueOf(kind).toLowerCase(Locale.ROOT), String.valueOf(tid).toLowerCase(Locale.ROOT),
                    gold instanceof Number n ? n.longValue() : 0, req));
        }
        return d;
    }

    private static List<ShopEntry> entries(List<Map<?, ?>> list) {
        List<ShopEntry> out = new ArrayList<>();
        for (Map<?, ?> m : list) {
            Object item = m.get("item");
            if (item == null) continue;
            Object amt = m.get("amount"), price = m.get("price"), lim = m.get("daily-limit"), lvl = m.get("min-level");
            Requirements req = new Requirements();
            if (lvl instanceof Number n) req.level = n.intValue();
            out.add(new ShopEntry(String.valueOf(item), amt instanceof Number n ? n.intValue() : 1,
                    price instanceof Number n ? n.longValue() : 1, lim instanceof Number n ? n.intValue() : 0, req));
        }
        return out;
    }

    public double price(String service, double def) { return servicePrices.getOrDefault(service, def); }
}
