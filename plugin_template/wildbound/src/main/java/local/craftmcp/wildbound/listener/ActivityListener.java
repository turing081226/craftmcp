package local.craftmcp.wildbound.listener;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.CustomItems;
import local.craftmcp.wildbound.core.Keys;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.PlacedBlockTracker;
import local.craftmcp.wildbound.progression.TargetMatcher;
import local.craftmcp.wildbound.skill.SkillEffects;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WaterMob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Translates vanilla gameplay events into Wildbound activities. */
public final class ActivityListener implements Listener {

    private static boolean survival(Player p) {
        return p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        boolean placed = PlacedBlockTracker.consume(b);
        if (!survival(p) || placed) return;
        Material m = b.getType();
        String name = m.name();
        if (b.getBlockData() instanceof Ageable age && SkillEffects.isCrop(m)) {
            if (age.getAge() >= age.getMaximumAge()) WB.activity.record(p, Activity.of(ActivityType.HARVEST, name));
            return;
        }
        if (m == Material.MELON || m == Material.PUMPKIN || m == Material.SUGAR_CANE || m == Material.COCOA) {
            WB.activity.record(p, Activity.of(ActivityType.HARVEST, name));
            return;
        }
        if (TargetMatcher.inTag("#logs", name)) {
            WB.activity.record(p, Activity.of(ActivityType.WOODCUT, name, 1, Set.of("#logs")));
            return;
        }
        Set<String> tags = new HashSet<>();
        if (SkillEffects.isOre(m)) tags.add("#ores");
        if (b.getY() < 0) tags.add("#deep");
        if (m.getHardness() > 0 && (TargetMatcher.inTag("#stone", name) || SkillEffects.isOre(m) || TargetMatcher.inTag("#earth", name)))
            WB.activity.record(p, Activity.of(ActivityType.MINE, name, 1, tags));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlockPlaced();
        PlacedBlockTracker.mark(b);
        if (!survival(p)) return;
        Material m = b.getType();
        if (SkillEffects.isCrop(m) || m == Material.MELON_STEM || m == Material.PUMPKIN_STEM) {
            WB.activity.record(p, Activity.of(ActivityType.PLANT, m.name()));
            return;
        }
        if (m.isSolid() || m.name().contains("GLASS") || m.name().endsWith("_STAIRS") || m.name().endsWith("_SLAB"))
            WB.activity.record(p, Activity.of(ActivityType.BUILD, m.name()));
    }

    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (r == CreatureSpawnEvent.SpawnReason.SPAWNER || r == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG)
            e.getEntity().getPersistentDataContainer().set(SPAWNER_KEY(), PersistentDataType.BYTE, (byte) 1);
    }

    private static org.bukkit.NamespacedKey spawnerKey;

    private static org.bukkit.NamespacedKey SPAWNER_KEY() {
        if (spawnerKey == null) spawnerKey = new org.bukkit.NamespacedKey(WB.plugin, "spawner");
        return spawnerKey;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null || dead instanceof Player && dead.equals(killer)) return;
        if (WB.npcs.npcIdOf(dead) != null) return;
        Set<String> tags = new HashSet<>();
        if (dead instanceof Monster || dead instanceof Slime || dead instanceof org.bukkit.entity.Phantom
                || dead instanceof org.bukkit.entity.Ghast || dead instanceof org.bukkit.entity.Shulker) tags.add("#hostile");
        if (dead instanceof Animals || dead instanceof WaterMob) tags.add("#animal");
        if (dead.getCustomName() != null) tags.add("#named");
        double mult = dead.getPersistentDataContainer().has(SPAWNER_KEY(), PersistentDataType.BYTE) ? WB.activity.spawnerMultiplier : 1.0;
        PlayerProfile kp = WB.profiles.get(killer);
        if (kp != null && tags.contains("#hostile")) {
            long streak = kp.addStat("kill_streak_no_damage", 1);
            kp.maxStat("best_no_damage_streak", streak);
        }
        WB.activity.record(killer, Activity.of(ActivityType.KILL, dead.getType().name(), 1, tags), mult);
        // reputation consequences
        if (kp != null) {
            if (dead instanceof Villager || dead instanceof IronGolem) {
                WB.reputation.change(kp, killer, "NOTORIETY", 15, "killed-villager", true);
                WB.reputation.change(kp, killer, "TRUST", -10, "killed-villager", true);
                Text.send(killer, "&c마을 사람들이 당신을 두려워하기 시작합니다... (악명 증가)");
            } else if (dead instanceof Player victim) {
                PlayerProfile vp = WB.profiles.get(victim);
                if (vp != null && vp.rep("NOTORIETY") >= 30) {
                    WB.reputation.change(kp, killer, "HONOR", 10, "killed-outlaw", false);
                    WB.reputation.change(kp, killer, "FAME", 5, "killed-outlaw", false);
                } else {
                    WB.reputation.change(kp, killer, "NOTORIETY", 5, "pvp-kill", true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        PlayerProfile p = WB.profiles.get(e.getEntity());
        if (p == null) return;
        p.addStat("deaths", 1);
        p.stats.put("kill_streak_no_damage", 0L);
        p.stats.put("alive_since", System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item item)) return;
        Material m = item.getItemStack().getType();
        Set<String> tags = new HashSet<>();
        if (m == Material.COD || m == Material.SALMON || m == Material.TROPICAL_FISH || m == Material.PUFFERFISH) tags.add("#fish");
        else tags.add("#treasure");
        WB.activity.record(e.getPlayer(), Activity.of(ActivityType.FISH, m.name(), 1, tags));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack result = e.getRecipe().getResult();
        int amount = result.getAmount();
        if (e.isShiftClick()) {
            int min = Integer.MAX_VALUE;
            for (ItemStack it : e.getInventory().getMatrix()) if (it != null && !it.getType().isAir()) min = Math.min(min, it.getAmount());
            amount = min == Integer.MAX_VALUE ? amount : amount * min;
        }
        WB.activity.record(p, Activity.of(ActivityType.CRAFT, result.getType().name(), Math.max(1, Math.min(64, amount))));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSmelt(FurnaceExtractEvent e) {
        if (e.getItemAmount() > 0) WB.activity.record(e.getPlayer(), Activity.of(ActivityType.SMELT, e.getItemType().name(), e.getItemAmount()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) {
        WB.activity.record(e.getEnchanter(), Activity.of(ActivityType.ENCHANT, e.getItem().getType().name(), Math.max(1, e.getExpLevelCost() / 10)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent e) {
        if (e.getBreeder() instanceof Player p) WB.activity.record(p, Activity.of(ActivityType.BREED, e.getEntity().getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTame(EntityTameEvent e) {
        if (e.getOwner() instanceof Player p) WB.activity.record(p, Activity.of(ActivityType.TAME, e.getEntity().getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        ItemStack it = e.getItem();
        String custom = CustomItems.idOf(it);
        PlayerProfile prof = WB.profiles.get(p);
        if ("mana_tonic".equals(custom) && prof != null) {
            WB.magic.restoreMana(prof, 60);
            Text.send(p, "&b마나가 회복되었습니다.");
        } else if ("explorer_ration".equals(custom)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 300, 0));
        }
        if (it.getType().isEdible()) WB.activity.record(p, Activity.of(ActivityType.EAT, it.getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p) || !survival(p)) return;
        ItemStack it = e.getItem().getItemStack();
        Material m = it.getType();
        WB.activity.record(p, Activity.of(ActivityType.PICKUP, m.name(), it.getAmount()));
        PlayerProfile prof = WB.profiles.get(p);
        if (prof != null && WB.discoveries.rareItems().contains(m)) {
            WB.discoveries.discover(prof, p, "item:" + m.name().toLowerCase(Locale.ROOT), Text.pretty(m.name()), "RARE_ITEM");
        }
        String custom = CustomItems.idOf(it);
        if (prof != null && custom != null) WB.discoveries.discover(prof, p, "item:" + custom, Text.strip(it.getItemMeta().getDisplayName()), "RARE_ITEM");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLoot(LootGenerateEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        String key = e.getLootTable().getKey().getKey(); // e.g. chests/desert_pyramid
        if (!key.startsWith("chests/")) return;
        WB.activity.record(p, Activity.of(ActivityType.LOOT, key.substring(7).toUpperCase(Locale.ROOT)));
        String name = WB.discoveries.structures().get(key);
        if (name != null) {
            String id = key.substring(7).replace('/', '_');
            WB.discoveries.discover(prof, p, "structure:" + id, name, "STRUCTURE");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVillagerTrade(InventoryClickEvent e) {
        if (e.getInventory().getType() != InventoryType.MERCHANT || e.getRawSlot() != 2) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack res = e.getCurrentItem();
        if (res == null || res.getType().isAir()) return;
        Entity holder = e.getInventory().getHolder() instanceof Entity en ? en : null;
        if (holder != null && WB.npcs.npcIdOf(holder) != null) return;
        WB.activity.record(p, Activity.of(ActivityType.VILLAGER_TRADE, res.getType().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getYaw() != e.getTo().getYaw() || e.getFrom().getPitch() != e.getTo().getPitch()) WB.activity.touch(e.getPlayer());
    }
}
