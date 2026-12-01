package local.craftmcp.wildbound.listener;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.PlacedBlockTracker;
import local.craftmcp.wildbound.progression.TargetMatcher;
import local.craftmcp.wildbound.skill.SkillEffects;
import local.craftmcp.wildbound.skill.SkillService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Behavioural perks from professions, traits and passive skills: bonus drops, auto-smelt, treasure,
 * loot luck, anvil discount, potion mastery, debuff resistance, tool durability, Timber, engineer and
 * artisan crafting bonuses, Hero-of-the-Village trading and crop protection.
 */
public final class PerkListener implements Listener {
    private static final Set<PotionEffectType> NEGATIVE = Set.of(PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.SLOW,
            PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS, PotionEffectType.HUNGER, PotionEffectType.CONFUSION,
            PotionEffectType.SLOW_DIGGING, PotionEffectType.DARKNESS, PotionEffectType.LEVITATION);
    private static final Map<Material, Material> SMELT = new EnumMap<>(Material.class);
    private static final List<Material> FISH_TREASURE = List.of(Material.NAUTILUS_SHELL, Material.NAME_TAG, Material.SADDLE,
            Material.EMERALD, Material.GOLD_INGOT, Material.PRISMARINE_CRYSTALS, Material.EXPERIENCE_BOTTLE);
    private static final Set<String> ENGINEER = Set.of("REPEATER", "COMPARATOR", "PISTON", "STICKY_PISTON", "OBSERVER", "HOPPER",
            "DISPENSER", "DROPPER", "RAIL", "POWERED_RAIL", "DETECTOR_RAIL", "ACTIVATOR_RAIL", "REDSTONE_TORCH", "LEVER", "DAYLIGHT_DETECTOR", "TARGET");

    static {
        SMELT.put(Material.RAW_IRON, Material.IRON_INGOT);
        SMELT.put(Material.RAW_GOLD, Material.GOLD_INGOT);
        SMELT.put(Material.RAW_COPPER, Material.COPPER_INGOT);
    }

    private final Set<Location> naturalBreaks = new HashSet<>();

    private static double rand() { return ThreadLocalRandom.current().nextDouble(); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakCheck(BlockBreakEvent e) {
        if (e.getPlayer().getGameMode() == GameMode.CREATIVE) return;
        if (!PlacedBlockTracker.isPlaced(e.getBlock())) naturalBreaks.add(e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent e) {
        Location loc = e.getBlock().getLocation();
        if (!naturalBreaks.remove(loc)) return;
        Player p = e.getPlayer();
        Material type = e.getBlockState().getType();
        String name = type.name();
        ItemStack tool = p.getInventory().getItemInMainHand();
        boolean silk = tool != null && tool.containsEnchantment(Enchantment.SILK_TOUCH);
        List<Item> items = e.getItems();
        if (items.isEmpty()) return;
        if (SkillEffects.isOre(type) && !silk) {
            if (WB.stats.flag(p, "auto_smelt") && rand() < 0.35) {
                for (Item it : items) {
                    Material out = SMELT.get(it.getItemStack().getType());
                    if (out != null) {
                        it.setItemStack(new ItemStack(out, it.getItemStack().getAmount()));
                        Fx.particle(loc.clone().add(0.5, 0.5, 0.5), Particle.FLAME, 8, 0.3, 0.02);
                    }
                }
            }
            if (rand() < WB.stats.get(p, "ore_double_chance")) {
                duplicate(items.get(0), loc);
                Fx.particle(loc.clone().add(0.5, 0.5, 0.5), Particle.WAX_ON, 10, 0.3, 0.1);
                Fx.sound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.8f);
                WB.hud.flash(p, "&e광맥 보너스!");
            }
        } else if (TargetMatcher.inTag("#logs", name)) {
            if (rand() < WB.stats.get(p, "log_bonus_chance")) duplicate(items.get(0), loc);
        } else if (SkillEffects.isCrop(type) || type == Material.MELON || type == Material.PUMPKIN) {
            boolean bonus = rand() < WB.stats.get(p, "crop_bonus_chance");
            boolean festival = WB.events != null && WB.events.multiplier(ActivityType.HARVEST) > 1;
            if (bonus || festival) {
                for (Item it : items) {
                    Material m = it.getItemStack().getType();
                    if (m == Material.WHEAT_SEEDS || m == Material.BEETROOT_SEEDS) continue;
                    duplicate(it, loc);
                    break;
                }
                Fx.particle(loc.clone().add(0.5, 0.5, 0.5), Particle.VILLAGER_HAPPY, 6, 0.3, 0);
            }
        }
    }

    private static void duplicate(Item src, Location loc) {
        ItemStack copy = src.getItemStack().clone();
        copy.setAmount(Math.max(1, Math.min(copy.getMaxStackSize(), copy.getAmount())));
        loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), copy);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTimber(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block start = e.getBlock();
        if (!TargetMatcher.inTag("#logs", start.getType().name())) return;
        int rank = SkillEffects.consumeCharge(SkillEffects.timber, p.getUniqueId());
        if (rank <= 0) return;
        SkillService.Def d = WB.skills.def("timber");
        int max = d == null ? 48 : (int) WB.skills.param(d, "max-logs", rank, 48);
        Set<Block> seen = new HashSet<>();
        Deque<Block> q = new ArrayDeque<>();
        q.add(start);
        seen.add(start);
        int felled = 0;
        ItemStack tool = p.getInventory().getItemInMainHand();
        while (!q.isEmpty() && felled < max) {
            Block b = q.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                Block n = b.getRelative(dx, dy, dz);
                if (seen.contains(n) || !TargetMatcher.inTag("#logs", n.getType().name()) || PlacedBlockTracker.isPlaced(n)) continue;
                seen.add(n);
                q.add(n);
            }
            if (b.equals(start)) continue;
            b.breakNaturally(tool);
            felled++;
        }
        if (felled > 0) {
            Fx.soundAt(start.getLocation(), Sound.BLOCK_WOOD_BREAK, 1f, 0.6f);
            Fx.particle(start.getLocation().add(0.5, 2, 0.5), Particle.CRIT, 30, 1.0, 0.1);
            WB.activity.record(p, Activity.of(ActivityType.WOODCUT, start.getType().name(), felled, Set.of("#logs")));
            WB.hud.flash(p, "&6Timber! &e원목 " + (felled + 1) + "개");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        Player p = e.getPlayer();
        if (rand() < WB.stats.get(p, "fish_treasure_chance")) {
            ItemStack t = new ItemStack(FISH_TREASURE.get(ThreadLocalRandom.current().nextInt(FISH_TREASURE.size())));
            for (ItemStack left : p.getInventory().addItem(t).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
            Fx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 2f);
            WB.hud.flash(p, "&b낚시 보물: " + local.craftmcp.wildbound.core.Text.pretty(t.getType().name()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLootBonus(LootGenerateEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getLoot().isEmpty()) return;
        if (rand() < WB.stats.get(p, "loot_bonus_chance")) {
            ItemStack extra = e.getLoot().get(ThreadLocalRandom.current().nextInt(e.getLoot().size())).clone();
            e.getLoot().add(extra);
            Bukkit.getScheduler().runTask(WB.plugin, () -> WB.hud.flash(p, "&6보물 본능: 추가 전리품!"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvil(PrepareAnvilEvent e) {
        if (!(e.getView().getPlayer() instanceof Player p)) return;
        double disc = WB.stats.get(p, "anvil_discount");
        if (disc <= 0) return;
        int cost = e.getInventory().getRepairCost();
        if (cost > 1) e.getInventory().setRepairCost(Math.max(1, (int) Math.round(cost * (1 - Math.min(0.6, disc)))));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotion(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getNewEffect() == null) return;
        if (e.getCause() == EntityPotionEffectEvent.Cause.PLUGIN) return;
        if (e.getAction() != EntityPotionEffectEvent.Action.ADDED && e.getAction() != EntityPotionEffectEvent.Action.CHANGED) return;
        PotionEffect eff = e.getNewEffect();
        if (eff.getDuration() <= 0 || eff.isInfinite()) return;
        double factor = 1;
        if (NEGATIVE.contains(eff.getType())) factor = 1 - Math.min(0.6, WB.stats.get(p, "debuff_resist"));
        else if (e.getCause() == EntityPotionEffectEvent.Cause.POTION_DRINK || e.getCause() == EntityPotionEffectEvent.Cause.POTION_SPLASH)
            factor = 1 + WB.stats.get(p, "potion_duration");
        if (Math.abs(factor - 1) < 0.01) return;
        e.setCancelled(true);
        PotionEffect adjusted = new PotionEffect(eff.getType(), Math.max(1, (int) (eff.getDuration() * factor)), eff.getAmplifier(),
                eff.isAmbient(), eff.hasParticles(), eff.hasIcon());
        Bukkit.getScheduler().runTask(WB.plugin, () -> p.addPotionEffect(adjusted));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onToolDamage(PlayerItemDamageEvent e) {
        Player p = e.getPlayer();
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null || !e.getItem().getType().name().endsWith("_PICKAXE")) return;
        int rank = prof.skillRank("efficient_mining");
        if (rank <= 0) return;
        SkillService.Def d = WB.skills.def("efficient_mining");
        if (rand() < WB.skills.param(d, "durability-save", rank, 0.2)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraftBonus(CraftItemEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || e.isShiftClick()) return;
        ItemStack result = e.getCurrentItem();
        if (result == null || result.getType().isAir()) return;
        String n = result.getType().name();
        if (WB.stats.flag(p, "engineer") && ENGINEER.contains(n) && rand() < 0.2) {
            Bukkit.getScheduler().runTask(WB.plugin, () -> {
                for (ItemStack left : p.getInventory().addItem(new ItemStack(result.getType(), 1)).values())
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                WB.hud.flash(p, "&6효율적 조립: 추가 생산!");
            });
        } else if (WB.stats.flag(p, "artisan") && (n.endsWith("_STAIRS") || n.endsWith("_SLAB") || n.endsWith("_WALL")
                || n.endsWith("_PANE") || n.contains("TERRACOTTA")) && rand() < 0.2) {
            Bukkit.getScheduler().runTask(WB.plugin, () -> {
                for (ItemStack left : p.getInventory().addItem(new ItemStack(result.getType(), Math.max(1, result.getAmount() / 2))).values())
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                WB.hud.flash(p, "&6장인의 손길: 추가 생산!");
            });
        } else if (WB.stats.flag(p, "blacksmith") && result.getType().getMaxDurability() > 0 && rand() < 0.25
                && !result.containsEnchantment(Enchantment.DURABILITY)) {
            ItemStack better = result.clone();
            better.addUnsafeEnchantment(Enchantment.DURABILITY, 1);
            e.setCurrentItem(better);
            WB.hud.flash(p, "&6대장장이의 솜씨: 내구성 I 부여!");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMerchant(InventoryOpenEvent e) {
        if (e.getInventory().getType() != InventoryType.MERCHANT || !(e.getPlayer() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof Villager v) || WB.npcs.npcIdOf(v) != null) return;
        if (WB.stats.flag(p, "trader_hero")) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.HERO_OF_THE_VILLAGE, 20 * 60, WB.stats.flag(p, "negotiator") ? 1 : 0, false, false));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onTrample(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL || e.getClickedBlock() == null || e.getClickedBlock().getType() != Material.FARMLAND) return;
        if (WB.stats.flag(e.getPlayer(), "light_footed")) e.setCancelled(true);
    }

    static boolean isAir(Block b) { return b.getType().isAir() || b.getRelative(BlockFace.UP).isPassable(); }
}
