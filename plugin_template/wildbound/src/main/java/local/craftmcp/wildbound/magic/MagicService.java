package local.craftmcp.wildbound.magic;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.MasteryMath;
import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.core.CustomItems;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Mana, mastery per school, spell learning (auto / research / NPC / quest), catalysts and casting.
 * INT raises maximum mana and spell power; WIL raises regeneration and spell stability (fizzle).
 */
public final class MagicService {
    public static final List<String> SCHOOLS = List.of("ARCANE", "FIRE", "FROST", "NATURE", "STORM", "EARTH", "RADIANCE", "SHADOW");

    public enum Learn { AUTO, RESEARCH, NPC, QUEST }

    public static final class SpellDef {
        public String id, name, koreanName, school, icon;
        public int tier = 1;
        public double mana = 10, cooldown = 2;
        public int stability = 0;
        public Learn learn = Learn.RESEARCH;
        public List<String> description = new ArrayList<>();
        public Requirements requires = new Requirements();
        public long researchGold;
        public final List<String> researchItems = new ArrayList<>();
        public final Map<String, Double> params = new LinkedHashMap<>();
        public int masteryRequired;

        public double p(String key, double def) { return params.getOrDefault(key, def); }
    }

    public record Catalyst(Material material, String customId, String school, double power) {}

    private final Map<String, SpellDef> defs = new LinkedHashMap<>();
    private final List<Catalyst> catalysts = new ArrayList<>();
    public double masteryPerCast = 6;
    public double powerPerMastery = 0.03;
    public double fizzleChancePerMissingWil = 0.08;
    public double eclipseRegenMultiplier = 2.0;
    public boolean pvp = false;

    public void load(ConfigurationSection root) {
        defs.clear();
        catalysts.clear();
        if (root == null) return;
        pvp = root.getBoolean("pvp", false);
        masteryPerCast = root.getDouble("mastery.xp-per-cast", 6);
        powerPerMastery = root.getDouble("mastery.power-per-level", 0.03);
        MasteryMath.base = root.getDouble("mastery.curve-base", 40);
        MasteryMath.exponent = root.getDouble("mastery.curve-exponent", 1.4);
        MasteryMath.maxLevel = root.getInt("mastery.max-level", 20);
        fizzleChancePerMissingWil = root.getDouble("fizzle-chance-per-missing-wil", 0.08);
        ConfigurationSection cats = root.getConfigurationSection("catalysts");
        if (cats != null) for (String k : cats.getKeys(false)) {
            ConfigurationSection c = cats.getConfigurationSection(k);
            if (c == null) continue;
            String custom = k.startsWith("wildbound:") ? k.substring(10) : null;
            Material m = custom == null ? Items.material(k, null) : null;
            if (custom == null && m == null) continue;
            catalysts.add(new Catalyst(m, custom, c.getString("school", "ANY").toUpperCase(Locale.ROOT), c.getDouble("power", 0.1)));
        }
        ConfigurationSection ss = root.getConfigurationSection("spells");
        if (ss == null) return;
        for (String id : ss.getKeys(false)) {
            ConfigurationSection s = ss.getConfigurationSection(id);
            if (s == null) continue;
            SpellDef d = new SpellDef();
            d.id = id.toLowerCase(Locale.ROOT);
            d.name = s.getString("name", Text.pretty(id));
            d.koreanName = s.getString("korean", d.name);
            d.school = s.getString("school", "ARCANE").toUpperCase(Locale.ROOT);
            d.icon = s.getString("icon", "BOOK");
            d.tier = s.getInt("tier", 1);
            d.mana = s.getDouble("mana", 10);
            d.cooldown = s.getDouble("cooldown", 2);
            d.stability = s.getInt("stability", 0);
            d.masteryRequired = s.getInt("mastery-required", 0);
            try {
                d.learn = Learn.valueOf(s.getString("learn", "RESEARCH").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                d.learn = Learn.RESEARCH;
            }
            d.description = s.getStringList("description");
            d.requires = Requirements.parse(s.getConfigurationSection("requires"));
            d.researchGold = s.getLong("research.gold", 0);
            d.researchItems.addAll(s.getStringList("research.items"));
            ConfigurationSection ps = s.getConfigurationSection("params");
            if (ps != null) for (String k : ps.getKeys(false)) d.params.put(k, ps.getDouble(k));
            defs.put(d.id, d);
        }
    }

    public Map<String, SpellDef> defs() { return defs; }

    public SpellDef def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    // ---- mana -----------------------------------------------------------------------------------

    public double maxMana(PlayerProfile p) { return Math.max(10, WB.stats.sheet(p).get("mana_max")); }

    public double regen(Player pl, PlayerProfile p) {
        double r = pl == null ? WB.stats.sheet(p).get("mana_regen") : WB.stats.get(pl, "mana_regen");
        if (WB.events != null && WB.events.isEclipse()) r *= eclipseRegenMultiplier;
        return r;
    }

    /** Called every 10 ticks. */
    public void regenTick() {
        for (Player pl : Bukkit.getOnlinePlayers()) {
            PlayerProfile p = WB.profiles.get(pl);
            if (p == null) continue;
            double max = maxMana(p);
            if (p.mana < max) p.mana = Math.min(max, p.mana + regen(pl, p) * 0.5);
            else if (p.mana > max) p.mana = max;
        }
    }

    public void restoreMana(PlayerProfile p, double amount) {
        p.mana = Math.min(maxMana(p), p.mana + amount);
    }

    // ---- mastery ------------------------------------------------------------------------------------

    public int mastery(PlayerProfile p, String school) {
        return MasteryMath.level(p.masteryXp.getOrDefault(school, 0.0));
    }

    public void addMastery(PlayerProfile p, Player pl, String school, double xp) {
        int before = mastery(p, school);
        p.masteryXp.merge(school, xp, Double::sum);
        int after = mastery(p, school);
        if (after > before) {
            WB.activity.markDirty(p.uuid);
            if (pl != null) {
                Fx.sound(pl, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1f, 1.5f);
                Text.send(pl, "&d" + Text.pretty(school) + " 마법 숙달 &5Lv." + after + "&d 달성! &7(주문 위력 증가)");
            }
        }
    }

    public void addMasteryToAll(PlayerProfile p, double xp) {
        Player pl = Bukkit.getPlayer(p.uuid);
        for (String s : SCHOOLS) if (p.masteryXp.containsKey(s)) addMastery(p, pl, s, xp);
        if (p.masteryXp.isEmpty()) addMastery(p, pl, "ARCANE", xp);
    }

    // ---- learning -----------------------------------------------------------------------------------

    public boolean learn(PlayerProfile p, Player pl, String id, String source) {
        SpellDef d = def(id);
        if (d == null || p.spells.contains(d.id)) return false;
        p.spells.add(d.id);
        p.masteryXp.putIfAbsent(d.school, 0.0);
        if (p.hotbar.size() < local.craftmcp.wildbound.skill.SkillService.HOTBAR_SIZE) p.hotbar.add("spell:" + d.id);
        WB.discoveries.discover(p, pl, "magic:" + d.id, d.name, "MAGIC");
        WB.activity.markDirty(p.uuid);
        if (pl != null) {
            Fx.sound(pl, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1f, 1.2f);
            Fx.particle(pl.getLocation().add(0, 1.2, 0), Particle.ENCHANTMENT_TABLE, 60, 0.6, 0.5);
            Text.title(pl, "&5주문 습득", "&d" + d.name + " &7(" + d.koreanName + ")");
            Text.send(pl, "&d새 주문 &5" + d.name + "&d을(를) 익혔습니다. &7/cast " + d.id + " 또는 Arcane Focus로 시전");
        }
        return true;
    }

    public void checkAuto(PlayerProfile p, Player pl) {
        for (SpellDef d : defs.values()) {
            if (d.learn == Learn.AUTO && !p.spells.contains(d.id) && d.requires.met(p)) learn(p, pl, d.id, "auto");
        }
    }

    public enum ResearchResult { OK, UNKNOWN, KNOWN, NOT_RESEARCHABLE, REQUIREMENTS, MASTERY, GOLD, ITEMS }

    public boolean meetsResearch(PlayerProfile p, SpellDef d) {
        return d.requires.met(p) && mastery(p, d.school) >= d.masteryRequired;
    }

    /** Consumes catalysts and gold to learn a spell. Items are verified before anything is taken. */
    public ResearchResult research(Player pl, PlayerProfile p, String id) {
        SpellDef d = def(id);
        if (d == null) return ResearchResult.UNKNOWN;
        if (p.spells.contains(d.id)) return ResearchResult.KNOWN;
        if (d.learn != Learn.RESEARCH) return ResearchResult.NOT_RESEARCHABLE;
        if (!d.requires.met(p)) return ResearchResult.REQUIREMENTS;
        if (mastery(p, d.school) < d.masteryRequired) return ResearchResult.MASTERY;
        List<ItemStack> need = local.craftmcp.wildbound.progression.RewardService.parseItems(d.researchItems);
        for (ItemStack it : need) if (!hasItem(pl, it)) return ResearchResult.ITEMS;
        if (p.gold < d.researchGold) return ResearchResult.GOLD;
        if (d.researchGold > 0 && !WB.economy.withdraw(p, d.researchGold, "research:" + d.id)) return ResearchResult.GOLD;
        for (ItemStack it : need) removeItem(pl, it);
        p.addStat("research_done", 1);
        learn(p, pl, d.id, "research");
        return ResearchResult.OK;
    }

    public static boolean hasItem(Player pl, ItemStack it) {
        String custom = CustomItems.idOf(it);
        int need = it.getAmount();
        for (ItemStack s : pl.getInventory().getStorageContents()) {
            if (s == null) continue;
            if (custom != null ? custom.equals(CustomItems.idOf(s)) : (s.getType() == it.getType() && CustomItems.idOf(s) == null)) {
                need -= s.getAmount();
                if (need <= 0) return true;
            }
        }
        return need <= 0;
    }

    public static void removeItem(Player pl, ItemStack it) {
        String custom = CustomItems.idOf(it);
        int need = it.getAmount();
        ItemStack[] contents = pl.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && need > 0; i++) {
            ItemStack s = contents[i];
            if (s == null) continue;
            boolean match = custom != null ? custom.equals(CustomItems.idOf(s)) : (s.getType() == it.getType() && CustomItems.idOf(s) == null);
            if (!match) continue;
            int take = Math.min(need, s.getAmount());
            s.setAmount(s.getAmount() - take);
            pl.getInventory().setItem(i, s.getAmount() <= 0 ? null : s);
            need -= take;
        }
    }

    // ---- casting --------------------------------------------------------------------------------------

    public double catalystBonus(Player pl, String school) {
        ItemStack off = pl.getInventory().getItemInOffHand();
        if (off == null || off.getType().isAir()) return 0;
        String custom = CustomItems.idOf(off);
        double best = 0;
        for (Catalyst c : catalysts) {
            boolean match = c.customId() != null ? c.customId().equals(custom) : (custom == null && off.getType() == c.material());
            if (match && (c.school().equals("ANY") || c.school().equals(school))) best = Math.max(best, c.power());
        }
        return best;
    }

    public double power(Player pl, PlayerProfile p, SpellDef d) {
        double power = 1.0 + WB.stats.get(pl, "spell_power") + mastery(p, d.school) * powerPerMastery + catalystBonus(pl, d.school);
        if (WB.events != null && WB.events.isEclipse()) power += d.school.equals("SHADOW") ? 0.5 : 0.25;
        return power;
    }

    public boolean cast(Player pl, String id) {
        PlayerProfile p = WB.profiles.get(pl);
        SpellDef d = def(id);
        if (p == null || d == null) {
            Text.send(pl, "&c알 수 없는 주문입니다.");
            return false;
        }
        if (!p.spells.contains(d.id)) {
            Text.send(pl, "&c아직 익히지 않은 주문입니다: " + d.name);
            return false;
        }
        if (pl.isDead()) return false;
        String key = "spell:" + d.id;
        long rem = WB.skills.remainingMs(pl.getUniqueId(), key);
        if (rem > 0) {
            WB.skills.feedback(pl, "&c" + d.name + " 재사용 대기: " + String.format("%.1f", rem / 1000.0) + "초");
            return false;
        }
        double cost = d.mana * (1 - Math.min(0.3, WB.stats.get(pl, "mana_cost_reduction")));
        if (p.mana < cost) {
            WB.skills.feedback(pl, "&c마나 부족 (" + (int) p.mana + "/" + (int) cost + ")");
            Fx.error(pl);
            return false;
        }
        // Spell stability: casting above your willpower may fizzle, wasting half the mana.
        int missing = d.stability - p.attr("WIL") - mastery(p, d.school) / 2;
        if (missing > 0 && ThreadLocalRandom.current().nextDouble() < Math.min(0.6, missing * fizzleChancePerMissingWil)) {
            p.mana -= cost / 2;
            WB.skills.setCooldown(pl, key, d.cooldown / 2);
            Fx.particle(pl.getEyeLocation(), Particle.SMOKE_NORMAL, 15, 0.2, 0.02);
            Fx.sound(pl, Sound.BLOCK_FIRE_EXTINGUISH, 0.8f, 1.4f);
            WB.skills.feedback(pl, "&8주문이 불안정하여 흩어졌습니다! &7(WIL 또는 숙달 부족)");
            return false;
        }
        boolean ok;
        try {
            ok = Spells.cast(pl, p, d, power(pl, p, d));
        } catch (RuntimeException ex) {
            WB.plugin.getLogger().warning("Spell " + d.id + " failed: " + ex);
            ok = false;
        }
        if (!ok) return false;
        p.mana = Math.max(0, p.mana - cost);
        WB.skills.setCooldown(pl, key, d.cooldown);
        addMastery(p, pl, d.school, masteryPerCast * d.tier);
        WB.activity.record(pl, Activity.of(ActivityType.CAST, d.id, 1, java.util.Set.of("#" + d.school.toLowerCase(Locale.ROOT))));
        return true;
    }
}
