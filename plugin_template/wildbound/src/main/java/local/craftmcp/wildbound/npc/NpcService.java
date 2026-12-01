package local.craftmcp.wildbound.npc;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Keys;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.MarketService;
import local.craftmcp.wildbound.gui.menus.NpcMenu;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.RewardService;
import local.craftmcp.wildbound.quest.QuestService;
import local.craftmcp.wildbound.reputation.ReputationService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Interactive NPCs. Placements are persisted in the database; the villager entities themselves are
 * non-persistent and re-created whenever their chunk is loaded, so there are never duplicates or
 * orphaned NPCs after a crash. NPCs are invulnerable and open a role-specific GUI on interaction.
 */
public final class NpcService implements Listener {
    private final Map<String, NpcDef> defs = new LinkedHashMap<>();
    private final Map<String, Location> placements = new LinkedHashMap<>();
    private final Map<String, UUID> entities = new HashMap<>();
    private final Map<String, Long> treasury = new HashMap<>();
    private String treasuryDay = "";
    private final Map<UUID, Long> lastInteract = new HashMap<>();

    public void load(ConfigurationSection root) {
        defs.clear();
        if (root == null) return;
        ConfigurationSection ns = root.getConfigurationSection("npcs");
        if (ns == null) return;
        for (String id : ns.getKeys(false)) {
            ConfigurationSection s = ns.getConfigurationSection(id);
            if (s != null) defs.put(id.toLowerCase(Locale.ROOT), NpcDef.parse(id, s));
        }
    }

    public Map<String, NpcDef> defs() { return defs; }

    public NpcDef def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public Map<String, Location> placements() { return placements; }

    public String displayName(String id) {
        NpcDef d = def(id);
        return d == null ? Text.pretty(id) : Text.strip(d.name);
    }

    // ---- persistence ---------------------------------------------------------------------------

    public void loadState() {
        placements.clear();
        Map<String, String> rows = WB.db.sync(c -> {
            Map<String, String> out = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT k, v FROM kv_store WHERE ns='npc'")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.put(rs.getString(1), rs.getString(2));
                }
            }
            String day = local.craftmcp.wildbound.storage.Database.kvGet(c, "npc_treasury", "_day");
            if (day != null) out.put("__treasury_day", day);
            try (PreparedStatement ps = c.prepareStatement("SELECT k, v FROM kv_store WHERE ns='npc_treasury' AND k<>'_day'")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.put("__treasury:" + rs.getString(1), rs.getString(2));
                }
            }
            return out;
        });
        for (Map.Entry<String, String> e : rows.entrySet()) {
            if (e.getKey().equals("__treasury_day")) treasuryDay = e.getValue();
            else if (e.getKey().startsWith("__treasury:")) treasury.put(e.getKey().substring(11), Long.parseLong(e.getValue()));
            else {
                Location l = parseLoc(e.getValue());
                if (l != null) placements.put(e.getKey(), l);
            }
        }
    }

    private static String locString(Location l) {
        return l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw();
    }

    private static Location parseLoc(String s) {
        String[] p = s.split(",");
        if (p.length < 5) return null;
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), Float.parseFloat(p[4]), 0);
    }

    public boolean place(String id, Location loc) {
        NpcDef d = def(id);
        if (d == null) return false;
        despawn(d.id);
        Location l = loc.getBlock().getLocation().add(0.5, 0, 0.5);
        l.setYaw(loc.getYaw());
        placements.put(d.id, l);
        final String v = locString(l);
        WB.db.async(c -> {
            local.craftmcp.wildbound.storage.Database.kvPut(c, "npc", d.id, v);
            return null;
        });
        ensure(d.id);
        return true;
    }

    public boolean remove(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (placements.remove(key) == null) return false;
        despawn(key);
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM kv_store WHERE ns='npc' AND k=?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            }
            return null;
        });
        return true;
    }

    // ---- entities ------------------------------------------------------------------------------

    public void ensureAll() {
        for (String id : placements.keySet()) ensure(id);
    }

    public void ensure(String id) {
        Location l = placements.get(id);
        NpcDef d = defs.get(id);
        if (l == null || d == null || l.getWorld() == null) return;
        if (!l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) return;
        UUID eid = entities.get(id);
        Entity e = eid == null ? null : Bukkit.getEntity(eid);
        if (e != null && e.isValid()) {
            if (e.getLocation().distanceSquared(l) > 1) e.teleport(l);
            return;
        }
        entities.put(id, spawnEntity(d, l, true).getUniqueId());
    }

    public Entity spawnEntity(NpcDef d, Location l, boolean nameVisible) {
        Class<? extends AbstractVillager> type = "WANDERING_TRADER".equalsIgnoreCase(d.entity) ? WanderingTrader.class : Villager.class;
        AbstractVillager v = l.getWorld().spawn(l, type);
        v.setPersistent(false);
        v.setRemoveWhenFarAway(false);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setSilent(true);
        v.setCollidable(false);
        v.setCustomName(Text.c(d.name));
        v.setCustomNameVisible(nameVisible);
        v.getPersistentDataContainer().set(Keys.NPC, PersistentDataType.STRING, d.id);
        if (v instanceof Villager vil) {
            try {
                vil.setProfession(Villager.Profession.valueOf(d.villagerProfession.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                vil.setProfession(Villager.Profession.NONE);
            }
            try {
                vil.setVillagerType(Villager.Type.valueOf(d.villagerType.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                // keep default
            }
            vil.setVillagerLevel(5);
            vil.setVillagerExperience(1);
        }
        return v;
    }

    public void despawn(String id) {
        UUID eid = entities.remove(id);
        Entity e = eid == null ? null : Bukkit.getEntity(eid);
        if (e != null) e.remove();
    }

    public void despawnAll() {
        for (String id : new ArrayList<>(entities.keySet())) despawn(id);
    }

    /** Removes stray NPC entities left behind (e.g. from a crash before they were non-persistent). */
    public int cleanupStrays() {
        int n = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntitiesByClass(AbstractVillager.class)) {
                String id = e.getPersistentDataContainer().get(Keys.NPC, PersistentDataType.STRING);
                if (id == null) continue;
                UUID known = entities.get(id);
                if (known == null || !known.equals(e.getUniqueId())) {
                    if (!temporary.containsKey(e.getUniqueId())) {
                        e.remove();
                        n++;
                    }
                }
            }
        }
        return n;
    }

    private final Map<UUID, String> temporary = new HashMap<>();

    /** Temporary NPC for world events (caravan, lost explorer). */
    public Entity spawnTemporary(String defId, Location l) {
        NpcDef d = def(defId);
        if (d == null) return null;
        Entity e = spawnEntity(d, l, true);
        temporary.put(e.getUniqueId(), defId);
        return e;
    }

    public void removeTemporary(Entity e) {
        if (e == null) return;
        temporary.remove(e.getUniqueId());
        e.remove();
    }

    public String npcIdOf(Entity e) {
        return e.getPersistentDataContainer().get(Keys.NPC, PersistentDataType.STRING);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        if (placements.isEmpty()) return;
        Bukkit.getScheduler().runTask(WB.plugin, () -> {
            for (Map.Entry<String, Location> p : placements.entrySet()) {
                Location l = p.getValue();
                if (l.getWorld() == e.getWorld() && (l.getBlockX() >> 4) == e.getChunk().getX() && (l.getBlockZ() >> 4) == e.getChunk().getZ())
                    ensure(p.getKey());
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEntityEvent e) {
        String id = npcIdOf(e.getRightClicked());
        if (id == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (WB.events != null && WB.events.onNpcInteract(e.getPlayer(), e.getRightClicked(), id)) return;
        interact(e.getPlayer(), id);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (npcIdOf(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onTransform(EntityTransformEvent e) {
        if (npcIdOf(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() != null && npcIdOf(e.getTarget()) != null) e.setCancelled(true);
    }

    // ---- interaction -------------------------------------------------------------------------------

    public void interact(Player p, String npcId) {
        NpcDef d = def(npcId);
        PlayerProfile prof = WB.profiles.get(p);
        if (d == null || prof == null) return;
        long now = System.currentTimeMillis();
        Long last = lastInteract.get(p.getUniqueId());
        if (last != null && now - last < 400) return;
        lastInteract.put(p.getUniqueId(), now);
        WB.discoveries.discover(prof, p, "npc:" + d.id, Text.strip(d.name), "NPC");
        WB.activity.record(p, Activity.of(ActivityType.INTERACT, d.id));
        String day = QuestService.dayKey();
        if (prof.counter(day, "npc-greet:" + d.id) < 1) {
            prof.addCounter(day, "npc-greet:" + d.id, 1);
            WB.reputation.changeNpc(prof, d.id, 1);
        }
        Text.raw(p, Text.c(d.name) + " &7» &f" + greeting(prof, d));
        Fx.sound(p, Sound.ENTITY_VILLAGER_AMBIENT, 0.8f, 1.1f);
        if (WB.reputation.tier(prof, d.id) == ReputationService.Tier.HOSTILE) {
            Text.send(p, "&c이 NPC는 당신과 거래하기를 거부합니다. (평판을 회복하세요)");
            return;
        }
        new NpcMenu(p, null, d).open();
    }

    public String greeting(PlayerProfile prof, NpcDef d) {
        ReputationService.Tier tier = WB.reputation.tier(prof, d.id);
        if (prof.rep("NOTORIETY") >= 50) {
            List<String> n = d.dialogue.get("NOTORIOUS");
            if (n != null && !n.isEmpty()) return pick(n, prof);
        }
        for (String prof0 : prof.professions) {
            String line = d.professionLines.get(prof0);
            if (line != null && ThreadLocalRandom.current().nextBoolean()) return line.replace("{player}", prof.name);
        }
        List<String> lines = d.dialogue.getOrDefault(tier.name(), d.dialogue.get("NEUTRAL"));
        if (lines == null || lines.isEmpty()) return "...";
        return pick(lines, prof);
    }

    private static String pick(List<String> lines, PlayerProfile prof) {
        return lines.get(ThreadLocalRandom.current().nextInt(lines.size())).replace("{player}", prof.name)
                .replace("{level}", String.valueOf(prof.level));
    }

    // ---- shop --------------------------------------------------------------------------------------

    private void rollTreasuryDay() {
        String day = QuestService.dayKey();
        if (day.equals(treasuryDay)) return;
        treasuryDay = day;
        treasury.clear();
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM kv_store WHERE ns='npc_treasury'")) {
                ps.executeUpdate();
            }
            local.craftmcp.wildbound.storage.Database.kvPut(c, "npc_treasury", "_day", day);
            return null;
        });
    }

    public long treasuryLeft(NpcDef d) {
        rollTreasuryDay();
        return treasury.getOrDefault(d.id, d.treasury);
    }

    private void spendTreasury(NpcDef d, long amount) {
        long left = Math.max(0, treasuryLeft(d) - amount);
        treasury.put(d.id, left);
        WB.db.async(c -> {
            local.craftmcp.wildbound.storage.Database.kvPut(c, "npc_treasury", d.id, String.valueOf(left));
            return null;
        });
    }

    public long buyPrice(PlayerProfile p, NpcDef d, NpcDef.ShopEntry e) {
        return Math.max(1, Math.round(e.price() * WB.reputation.buyMultiplier(p, d.id)));
    }

    public long sellPrice(PlayerProfile p, NpcDef d, NpcDef.ShopEntry e) {
        return Math.max(1, Math.round(e.price() * WB.reputation.sellMultiplier(p, d.id)));
    }

    /** Player buys {@code bundles} of an NPC's goods. */
    public boolean purchase(Player pl, NpcDef d, NpcDef.ShopEntry e, int bundles) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null || bundles <= 0) return false;
        if (!e.requires().met(p)) {
            Text.send(pl, "&c레벨 " + e.requires().level + " 이상만 구매할 수 있습니다.");
            return false;
        }
        ItemStack unit = RewardService.parseItem(e.item() + (e.item().startsWith("wildbound:") ? ":" : ":") + e.amount());
        if (unit == null) return false;
        long price = buyPrice(p, d, e) * bundles;
        if (p.gold < price) {
            Text.send(pl, "&cGold가 부족합니다. (필요: " + Text.num(price) + ")");
            Fx.error(pl);
            return false;
        }
        ItemStack total = unit.clone();
        total.setAmount(Math.min(unit.getMaxStackSize() * 4, unit.getAmount() * bundles));
        if (!MarketService.hasSpace(pl, total)) {
            Text.send(pl, "&c가방 공간이 부족합니다.");
            return false;
        }
        if (!WB.economy.withdraw(p, price, "npc-buy:" + d.id)) return false;
        for (int i = 0; i < bundles; i++) pl.getInventory().addItem(unit.clone());
        p.addStat("npc_purchases", bundles);
        WB.activity.record(pl, Activity.of(ActivityType.NPC_PURCHASE, unit.getType().name(), bundles));
        Fx.sound(pl, Sound.ENTITY_VILLAGER_YES, 0.8f, 1.2f);
        Text.send(pl, "&a구매: &f" + local.craftmcp.wildbound.core.Items.describe(unit) + " x" + bundles + " &7(-" + Text.num(price) + "G)");
        return true;
    }

    /** Player sells {@code bundles} to an NPC, limited by the per-player daily limit and NPC treasury. */
    public boolean sell(Player pl, NpcDef d, NpcDef.ShopEntry e, int bundles) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null || bundles <= 0) return false;
        ItemStack unit = RewardService.parseItem(e.item() + ":" + e.amount());
        if (unit == null) return false;
        String day = QuestService.dayKey();
        String key = "npc-sell:" + d.id + ":" + e.item();
        if (e.dailyLimit() > 0) {
            int used = (int) p.counter(day, key);
            bundles = Math.min(bundles, Math.max(0, e.dailyLimit() - used));
            if (bundles <= 0) {
                Text.send(pl, "&c오늘은 더 이상 이 물품을 팔 수 없습니다. (일일 한도)");
                return false;
            }
        }
        int have = 0;
        ItemStack probe = unit.clone();
        probe.setAmount(1);
        for (int i = bundles; i >= 1; i--) {
            probe.setAmount(unit.getAmount() * i);
            if (MagicService.hasItem(pl, probe)) {
                have = i;
                break;
            }
        }
        if (have == 0) {
            Text.send(pl, "&c판매할 물품이 부족합니다. (" + e.amount() + "개 단위)");
            return false;
        }
        long unitPrice = sellPrice(p, d, e);
        long left = treasuryLeft(d);
        int affordable = (int) Math.min(have, left / Math.max(1, unitPrice));
        if (affordable <= 0) {
            Text.send(pl, "&c" + Text.strip(d.name) + "의 오늘 자금이 바닥났습니다. 내일 다시 오세요.");
            return false;
        }
        long total = unitPrice * affordable;
        ItemStack remove = unit.clone();
        remove.setAmount(unit.getAmount() * affordable);
        MagicService.removeItem(pl, remove);
        spendTreasury(d, total);
        WB.economy.deposit(p, total, "npc-sell:" + d.id);
        if (e.dailyLimit() > 0) p.addCounter(day, key, affordable);
        p.addStat("npc_sales", affordable);
        WB.activity.record(pl, Activity.of(ActivityType.NPC_SALE, unit.getType().name(), affordable));
        WB.reputation.changeNpc(p, d.id, 1);
        Fx.sound(pl, Sound.ENTITY_VILLAGER_YES, 0.8f, 1f);
        Text.send(pl, "&a판매: &f" + Text.pretty(unit.getType().name()) + " x" + remove.getAmount() + " &6(+" + Text.num(total) + "G)");
        return true;
    }

    // ---- services -------------------------------------------------------------------------------------

    public boolean repair(Player pl, NpcDef d) {
        PlayerProfile p = WB.profiles.get(pl);
        ItemStack it = pl.getInventory().getItemInMainHand();
        if (p == null || it == null || !(it.getItemMeta() instanceof Damageable dm) || dm.getDamage() <= 0) {
            Text.send(pl, "&c수리할 손상된 장비를 손에 들고 있어야 합니다.");
            return false;
        }
        long cost = Math.max(5, Math.round(dm.getDamage() * d.price("repair-per-durability", 0.5) * WB.reputation.buyMultiplier(p, d.id)));
        if (!WB.economy.withdraw(p, cost, "repair")) {
            Text.send(pl, "&c수리 비용 " + Text.num(cost) + " Gold가 부족합니다.");
            return false;
        }
        dm.setDamage(0);
        it.setItemMeta((ItemMeta) dm);
        Fx.sound(pl, Sound.BLOCK_ANVIL_USE, 0.8f, 1.2f);
        Text.send(pl, "&a장비를 완벽히 수리했습니다. &7(-" + Text.num(cost) + "G)");
        WB.activity.record(pl, Activity.of(ActivityType.REPAIR, it.getType().name()));
        return true;
    }

    public boolean reinforce(Player pl, NpcDef d) {
        PlayerProfile p = WB.profiles.get(pl);
        ItemStack it = pl.getInventory().getItemInMainHand();
        if (p == null || it == null || it.getType().getMaxDurability() <= 0) {
            Text.send(pl, "&c강화할 장비를 손에 들고 있어야 합니다.");
            return false;
        }
        int lvl = it.getEnchantmentLevel(Enchantment.DURABILITY);
        if (lvl >= 3) {
            Text.send(pl, "&c이미 최대로 강화된 장비입니다.");
            return false;
        }
        long cost = Math.round(d.price("reinforce-base", 300) * (lvl + 1));
        if (!WB.economy.withdraw(p, cost, "reinforce")) {
            Text.send(pl, "&c강화 비용 " + Text.num(cost) + " Gold가 부족합니다.");
            return false;
        }
        it.addUnsafeEnchantment(Enchantment.DURABILITY, lvl + 1);
        Fx.sound(pl, Sound.BLOCK_SMITHING_TABLE_USE, 1f, 1f);
        Text.send(pl, "&a장비를 강화했습니다: 내구성 " + (lvl + 1) + " &7(-" + Text.num(cost) + "G)");
        return true;
    }

    public boolean rest(Player pl, NpcDef d) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null) return false;
        long cost = Math.round(d.price("rest", 40) * WB.reputation.buyMultiplier(p, d.id));
        if (!WB.economy.withdraw(p, cost, "inn-rest")) {
            Text.send(pl, "&c숙박비 " + Text.num(cost) + " Gold가 부족합니다.");
            return false;
        }
        org.bukkit.attribute.AttributeInstance max = pl.getAttribute(org.bukkit.attribute.Attribute.GENERIC_MAX_HEALTH);
        pl.setHealth(max == null ? 20 : max.getValue());
        pl.setFoodLevel(20);
        pl.setSaturation(10);
        p.mana = WB.magic.maxMana(p);
        long minutes = (long) d.price("rested-minutes", 20);
        WB.activity.setRested(pl.getUniqueId(), System.currentTimeMillis() + minutes * 60_000);
        Fx.sound(pl, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 0.8f);
        Text.send(pl, "&a푹 쉬었습니다. 체력/허기/마나 회복, &e" + minutes + "분간 경험치 +10% &7(-" + Text.num(cost) + "G)");
        return true;
    }

    public String rumor(NpcDef d) {
        if (d.rumors.isEmpty()) return "요즘은 조용하군.";
        return d.rumors.get(ThreadLocalRandom.current().nextInt(d.rumors.size()));
    }

    /** Teach a skill or spell for gold. */
    public boolean teach(Player pl, NpcDef d, NpcDef.Teach t) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null) return false;
        boolean known = t.kind().equals("spell") ? p.spells.contains(t.id()) : p.skillRank(t.id()) > 0;
        if (known) {
            Text.send(pl, "&7이미 알고 있습니다.");
            return false;
        }
        if (!t.requires().met(p)) {
            Text.send(pl, "&c레벨 " + t.requires().level + " 이상이어야 배울 수 있습니다.");
            return false;
        }
        long cost = Math.round(t.gold() * WB.reputation.buyMultiplier(p, d.id));
        if (!WB.economy.withdraw(p, cost, "teach:" + t.id())) {
            Text.send(pl, "&cGold가 부족합니다. (필요: " + Text.num(cost) + ")");
            return false;
        }
        if (t.kind().equals("spell")) WB.magic.learn(p, pl, t.id(), "npc:" + d.id);
        else WB.skills.learn(p, pl, t.id(), "npc:" + d.id, true);
        WB.reputation.changeNpc(p, d.id, 5);
        return true;
    }
}
