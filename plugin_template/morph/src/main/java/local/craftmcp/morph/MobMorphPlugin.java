package local.craftmcp.morph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Turns a player into a mob.
 *
 * <p>Other players' clients are told (through ProtocolLib) that the player's entity is the mob, so they
 * see the mob's model, textures, animations and hitbox moving exactly with the player. No extra entity
 * follows the player. The morphed player keeps their own first-person view; {@code /morph self} shows
 * them a client-only copy of the mob for third-person view.
 */
public final class MobMorphPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Map<UUID, Disguise> disguises = new HashMap<>();
    private final Map<EntityType, MobProfile> profiles = new EnumMap<>(EntityType.class);
    private MobAbilities abilities;
    private AbilityItems abilityItems;
    private DisguiseNetwork network;
    private MobSkins skins;
    private BukkitTask syncTask;
    private boolean dealingPluginDamage;
    /** generic.scale exists only on Paper 1.20.5+; null on 1.20.1. */
    private Attribute scaleAttribute;

    @Override
    public void onEnable() {
        network = new DisguiseNetwork(this);
        abilities = new MobAbilities(this, network);
        abilityItems = new AbilityItems(this);
        skins = new MobSkins(this);
        skins.load();
        scaleAttribute = findScaleAttribute();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(abilityItems, this);
        getCommand("morph").setExecutor(this);
        getCommand("morph").setTabCompleter(this);
        syncTask = getServer().getScheduler().runTaskTimer(this, this::tick, 1L, 1L);
        getLogger().info("MobMorph enabled. Use /morph <mob>, /morph self, or /morph off.");
    }

    @Override
    public void onDisable() {
        if (syncTask != null) syncTask.cancel();
        for (UUID playerId : new ArrayList<>(disguises.keySet())) {
            Player player = getServer().getPlayer(playerId);
            if (player != null) restore(player);
            else disguises.remove(playerId).cancelTasks();
        }
        if (network != null) network.shutdown();
    }

    // --------------------------------------------------------------- command

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return true;
        }
        if (!player.hasPermission("mobmorph.use")) {
            player.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }
        if (args.length != 1) {
            player.sendMessage(ChatColor.YELLOW + "Usage: /morph <mob|off|self>");
            player.sendMessage(keyLine("key.attack", ": melee attack"));
            player.sendMessage(keyLine("key.use", ": selected special attack"));
            player.sendMessage(keyLine("key.swapOffhand", " (swap-hands key): switch special attack"));
            return true;
        }
        String arg = args[0].toLowerCase(Locale.ROOT);
        if (arg.equals("off") || arg.equals("human")) {
            if (restore(player)) player.sendMessage(ChatColor.GREEN + "You are back to your player appearance.");
            else player.sendMessage(ChatColor.YELLOW + "You are not morphed.");
            return true;
        }
        if (arg.equals("self")) {
            toggleSelfView(player);
            return true;
        }

        EntityType type;
        try {
            type = EntityType.valueOf(arg.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            player.sendMessage(ChatColor.RED + "Unknown mob type. Use Tab to see available types.");
            return true;
        }
        if (!isSupportedMob(type)) {
            player.sendMessage(ChatColor.RED + "That type cannot be used as a mob disguise.");
            return true;
        }
        if (!disguise(player, type)) {
            player.sendMessage(ChatColor.RED + "Could not create that mob here.");
            return true;
        }
        Disguise disguise = disguises.get(player.getUniqueId());
        boolean gotItem = abilities.hasAbility(type) && abilityItems.give(player, disguise);
        sendControls(player, type, gotItem);
        return true;
    }

    /** Shows the player's actual key bindings, so rebound keys are displayed correctly. */
    private static Component keyLine(String keybind, String suffix) {
        return Component.text(" ", NamedTextColor.GRAY)
                .append(Component.keybind(keybind).color(NamedTextColor.WHITE))
                .append(Component.text(suffix, NamedTextColor.GRAY));
    }

    private void sendControls(Player player, EntityType type, boolean gotItem) {
        String name = type.name().toLowerCase(Locale.ROOT);
        player.sendMessage(ChatColor.GREEN + "You are now a " + name + ". Other players see you as this mob.");
        player.sendMessage(keyLine("key.attack", ": " + name + " melee attack"));
        String primary = MobTraits.primaryHelp(type);
        String secondary = MobTraits.secondaryHelp(type);
        if (primary != null) {
            player.sendMessage(keyLine("key.use", ": use the selected attack"
                    + (gotItem ? " (hold the attack item in your hotbar)" : "")));
            player.sendMessage(ChatColor.GRAY + "   1: " + primary);
            if (secondary != null) {
                player.sendMessage(ChatColor.GRAY + "   2: " + secondary);
                player.sendMessage(keyLine("key.swapOffhand", " (swap-hands key): switch between attack 1 and 2"));
            }
            if (!gotItem) {
                player.sendMessage(ChatColor.YELLOW + " Your inventory is full, so no attack item was given. "
                        + "Hold any item to use attacks in the air.");
            }
        }
        if (skins.has(type)) player.sendMessage(ChatColor.GRAY + " Your own skin (first-person arm) is now the " + name + ".");
        if (MobTraits.canFly(type)) player.sendMessage(ChatColor.GRAY + " Double-tap jump to fly.");
        if (MobTraits.climbsWalls(type)) player.sendMessage(ChatColor.GRAY + " Face a wall to climb it; sneak to stop.");
        player.sendMessage(ChatColor.DARK_GRAY + " /morph self: see yourself as the mob in F5, /morph off: change back");
    }

    private void toggleSelfView(Player player) {
        Disguise disguise = disguises.get(player.getUniqueId());
        if (disguise == null) {
            player.sendMessage(ChatColor.YELLOW + "You are not morphed.");
            return;
        }
        disguise.showSelf = !disguise.showSelf;
        if (disguise.showSelf) network.showSelfView(player, disguise);
        else network.hideSelfView(player, disguise);
        player.sendMessage(ChatColor.GREEN + (disguise.showSelf
                ? "You now see yourself as the mob (press F5). A red dot marks where you aim."
                : "Self view off."));
    }

    // ------------------------------------------------------ morph lifecycle

    private boolean disguise(Player player, EntityType type) {
        MobProfile profile = profiles.get(type);
        if (profile == null) {
            profile = MobProfile.capture(player.getLocation(), type);
            if (profile == null) return false;
            profiles.put(type, profile);
        }
        restore(player, false); // the skin is swapped directly below, without a refresh in between
        Disguise disguise = new Disguise(player.getUniqueId(), profile);
        disguise.wasSilent = player.isSilent();
        disguise.hadAllowFlight = player.getAllowFlight();
        disguise.oldFlySpeed = player.getFlySpeed();
        disguises.put(player.getUniqueId(), disguise);

        player.setSilent(true); // player sounds are replaced by the mob's own sounds
        if (MobTraits.canFly(type)) {
            player.setAllowFlight(true);
            player.setFlySpeed(MobTraits.flySpeed(type));
            player.setFlying(true);
        }
        for (PotionEffect effect : MobTraits.passiveEffects(type)) {
            if (player.hasPotionEffect(effect.getType())) continue;
            player.addPotionEffect(effect);
            disguise.addedEffects.add(effect);
        }
        applyScale(player, disguise);
        network.start(player, disguise);
        // After start(), so the re-spawn that the profile change sends to observers is already rewritten to the mob.
        skins.apply(player, type);
        return true;
    }

    private boolean restore(Player player) {
        return restore(player, true);
    }

    private boolean restore(Player player, boolean restoreSkin) {
        Disguise disguise = disguises.remove(player.getUniqueId());
        if (disguise == null) return false;
        disguise.cancelTasks();
        abilityItems.removeAll(player);
        if (restoreSkin) skins.restore(player);
        network.stop(player, disguise);
        player.setSilent(disguise.wasSilent);
        for (PotionEffect effect : disguise.addedEffects) player.removePotionEffect(effect.getType());
        if (MobTraits.canFly(disguise.type)) {
            player.setFlySpeed(disguise.oldFlySpeed);
            GameMode mode = player.getGameMode();
            if (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) player.setAllowFlight(disguise.hadAllowFlight);
        }
        restoreScale(player, disguise);
        return true;
    }

    // -------------------------------------------------------- per-tick sync

    private void tick() {
        for (Disguise disguise : new ArrayList<>(disguises.values())) {
            Player player = getServer().getPlayer(disguise.owner);
            if (player == null || !player.isOnline()) {
                disguise.cancelTasks();
                disguises.remove(disguise.owner);
                continue;
            }
            if (player.isDead()) continue;
            maintainTraits(player, disguise);
            playMobSounds(player, disguise);
            network.tickSelfView(player, disguise);
            if (disguise.showSelf) showAimMarker(player);
        }
    }

    private static final Particle.DustOptions AIM_DUST = new Particle.DustOptions(Color.fromRGB(255, 60, 60), 0.7f);

    /**
     * The vanilla client hides the crosshair in third-person view, so while the self view is on, a small
     * red dot (visible only to this player) marks where their eyes are aiming - the same ray that
     * attacks and abilities use.
     */
    private static void showAimMarker(Player player) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        double range = 48;
        RayTraceResult hit = player.getWorld().rayTrace(eye, direction, range, FluidCollisionMode.NEVER, true, 0.1,
                entity -> !entity.equals(player));
        Vector point = hit != null ? hit.getHitPosition() : eye.toVector().add(direction.clone().multiply(range));
        // Pull the dot slightly toward the player so it is not hidden inside the block or entity it hit.
        point.subtract(direction.clone().multiply(0.15));
        player.spawnParticle(Particle.REDSTONE, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0, AIM_DUST);
    }

    private void maintainTraits(Player player, Disguise disguise) {
        EntityType type = disguise.type;
        GameMode mode = player.getGameMode();
        if (MobTraits.canFly(type) && !player.getAllowFlight()
                && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)) {
            player.setAllowFlight(true); // re-applied after a game mode change
        }
        for (PotionEffect effect : disguise.addedEffects) {
            if (!player.hasPotionEffect(effect.getType())) player.addPotionEffect(effect); // e.g. after milk
        }
        if (MobTraits.breathesUnderwater(type) && player.getRemainingAir() < player.getMaximumAir()) {
            player.setRemainingAir(player.getMaximumAir());
        }
        if (MobTraits.fireImmune(type) && player.getFireTicks() > 0) player.setFireTicks(0);
        if (MobTraits.climbsWalls(type)) climbWall(player);
    }

    /** Ambient sounds at the vanilla rate, and footsteps while walking. */
    private void playMobSounds(Player player, Disguise disguise) {
        MobProfile profile = disguise.profile;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (profile.ambientSound != null && random.nextInt(1000) < disguise.ambientCounter++) {
            disguise.ambientCounter = -80;
            playSound(player, profile.ambientSound, 1.0f);
        }
        Location now = player.getLocation();
        Location last = disguise.lastLocation;
        disguise.lastLocation = now;
        if (profile.stepSound == null || last == null || last.getWorld() != now.getWorld()) return;
        if (!player.isOnGround() || player.isFlying() || player.isSneaking()) return;
        double moved = Math.hypot(now.getX() - last.getX(), now.getZ() - last.getZ());
        if (moved > 1.0) return; // teleport
        disguise.stepDistance += moved;
        if (disguise.stepDistance > 1.6) {
            disguise.stepDistance = 0;
            now.getWorld().playSound(now, profile.stepSound, SoundCategory.HOSTILE, 0.15f, 1.0f);
        }
    }

    private static void playSound(Player player, Sound sound, float volume) {
        float pitch = (float) (0.8 + Math.random() * 0.4);
        player.getWorld().playSound(player.getLocation(), sound, SoundCategory.HOSTILE, volume, pitch);
    }

    private static void climbWall(Player player) {
        if (player.isFlying() || player.isSneaking() || player.isInsideVehicle()) return;
        Location location = player.getLocation();
        Vector forward = location.getDirection().setY(0);
        if (forward.lengthSquared() < 1.0E-4) return;
        forward.normalize().multiply(0.45);
        Block feet = location.clone().add(forward).getBlock();
        Block body = location.clone().add(forward).add(0, 1, 0).getBlock();
        if (feet.isPassable() && body.isPassable()) return;
        Vector velocity = player.getVelocity();
        if (velocity.getY() < 0.2) player.setVelocity(velocity.setY(0.2));
        player.setFallDistance(0f);
    }

    // ------------------------------------------------ camera height (1.20.5+)

    private static Attribute findScaleAttribute() {
        for (String key : new String[] {"scale", "generic.scale"}) {
            try {
                Attribute attribute = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(key));
                if (attribute != null) return attribute;
            } catch (RuntimeException ignored) {
                // Not available on this server version.
            }
        }
        return null;
    }

    private void applyScale(Player player, Disguise disguise) {
        if (scaleAttribute == null) return;
        AttributeInstance instance = player.getAttribute(scaleAttribute);
        if (instance == null) return;
        disguise.oldScale = instance.getBaseValue();
        double height = heightOf(disguise.type);
        instance.setBaseValue(Math.max(0.0625, Math.min(16.0, height / 1.8)));
    }

    private static double heightOf(EntityType type) {
        return switch (type) {
            case CHICKEN, RABBIT, SILVERFISH, ENDERMITE, BAT, BEE, PARROT, ALLAY, VEX, FROG, TADPOLE, COD,
                    TROPICAL_FISH, PUFFERFISH, SALMON, AXOLOTL -> 0.6;
            case CAT, OCELOT, FOX, WOLF, PIG, SPIDER, CAVE_SPIDER, TURTLE, PHANTOM -> 0.9;
            case GHAST -> 4.0;
            case ENDER_DRAGON -> 8.0;
            case WITHER -> 3.5;
            case IRON_GOLEM, ENDERMAN, WARDEN -> 2.9;
            default -> 1.8;
        };
    }

    private void restoreScale(Player player, Disguise disguise) {
        if (scaleAttribute == null || disguise.oldScale == null) return;
        AttributeInstance instance = player.getAttribute(scaleAttribute);
        if (instance != null) instance.setBaseValue(disguise.oldScale);
    }

    // ------------------------------------------------------------- abilities

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Disguise disguise = disguises.get(event.getPlayer().getUniqueId());
        if (disguise == null || !abilities.hasAbility(disguise.type)) return;
        event.setCancelled(true);
        abilities.cycle(event.getPlayer(), disguise);
        abilityItems.refresh(event.getPlayer(), disguise);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        Disguise disguise = disguises.get(event.getPlayer().getUniqueId());
        if (disguise == null || !abilities.hasAbility(disguise.type)) return;
        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);
        abilities.use(event.getPlayer(), disguise);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClickEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Disguise disguise = disguises.get(event.getPlayer().getUniqueId());
        if (disguise == null || !abilities.hasAbility(disguise.type)) return;
        event.setCancelled(true);
        abilities.use(event.getPlayer(), disguise);
    }

    // ---------------------------------------------------------------- damage

    /** A morphed player's left-click uses the mob's attack damage and on-hit effects. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMorphMelee(EntityDamageByEntityEvent event) {
        if (dealingPluginDamage || !(event.getDamager() instanceof Player attacker)) return;
        Disguise disguise = disguises.get(attacker.getUniqueId());
        if (disguise == null) return;
        if (event.getCause() == DamageCause.ENTITY_SWEEP_ATTACK) {
            event.setCancelled(true);
            return;
        }
        if (event.getCause() != DamageCause.ENTITY_ATTACK) return;
        event.setDamage(abilities.meleeDamage(disguise));
        if (event.getEntity() instanceof LivingEntity target) abilities.onMeleeHit(attacker, disguise, target);
    }

    /** Mob immunities: fire for nether mobs, drowning for water/undead mobs, falling for flyers. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMorphedPlayerDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Disguise disguise = disguises.get(player.getUniqueId());
        if (disguise == null) return;
        boolean immune = switch (event.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> MobTraits.fireImmune(disguise.type);
            case DROWNING -> MobTraits.breathesUnderwater(disguise.type);
            case FALL -> MobTraits.ignoresFallDamage(disguise.type);
            default -> false;
        };
        if (immune) event.setCancelled(true);
    }

    /** The player is silent, so play the mob's hurt sound (the red flash comes from the client itself). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMorphedPlayerHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getFinalDamage() <= 0) return;
        Disguise disguise = disguises.get(player.getUniqueId());
        if (disguise == null || disguise.profile.hurtSound == null) return;
        if (player.getHealth() - event.getFinalDamage() <= 0) return; // death sound plays instead
        playSound(player, disguise.profile.hurtSound, 1.0f);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Disguise disguise = disguises.get(player.getUniqueId());
        if (disguise == null) return;
        if (disguise.profile.deathSound != null) playSound(player, disguise.profile.deathSound, 1.0f);
        // Restore after the death animation so observers see the mob die.
        getServer().getScheduler().runTaskLater(this, () -> {
            if (disguises.get(player.getUniqueId()) == disguise) restore(player);
        }, 20L);
    }

    // --------------------------------------------------------- self view

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        resendSelfViewLater(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getFrom().getWorld() != event.getTo().getWorld()
                || event.getFrom().distanceSquared(event.getTo()) > 64 * 64) {
            resendSelfViewLater(event.getPlayer());
        }
    }

    private void resendSelfViewLater(Player player) {
        Disguise disguise = disguises.get(player.getUniqueId());
        if (disguise == null || !disguise.showSelf) return;
        getServer().getScheduler().runTaskLater(this, () -> {
            if (disguises.get(player.getUniqueId()) == disguise && player.isOnline()) network.resendSelfView(player, disguise);
        }, 5L);
    }

    // --------------------------------------------------------- mob behavior

    @EventHandler(ignoreCancelled = true)
    public void onMobTarget(EntityTargetLivingEntityEvent event) {
        if (!(event.getTarget() instanceof Player player) || !(event.getEntity() instanceof Enemy)) return;
        Disguise disguise = disguises.get(player.getUniqueId());
        if (disguise == null || !MobTraits.isHostile(disguise.type)) return;
        // Hostile mobs ignore a player disguised as a hostile mob unless that player attacks them.
        EntityTargetEvent.TargetReason reason = event.getReason();
        if (reason == EntityTargetEvent.TargetReason.CLOSEST_PLAYER
                || reason == EntityTargetEvent.TargetReason.CLOSEST_ENTITY
                || reason == EntityTargetEvent.TargetReason.RANDOM_TARGET) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        restore(event.getPlayer(), false);
        skins.forget(event.getPlayer().getUniqueId());
    }

    /** A player who died as a mob gets their real skin back after respawning (see MobSkins#restore). */
    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        getServer().getScheduler().runTaskLater(this, () -> skins.onRespawn(player), 1L);
    }

    // --------------------------------------------- helpers used by abilities

    boolean isActive(Disguise disguise) {
        return disguises.get(disguise.owner) == disguise;
    }

    /** The morphed player if the disguise is still active, else null. */
    Player online(Disguise disguise) {
        if (!isActive(disguise)) return null;
        Player player = getServer().getPlayer(disguise.owner);
        return player != null && player.isOnline() && !player.isDead() ? player : null;
    }

    /** Runs an action later, only if the disguise is still active; cancelled on unmorph. */
    void later(Disguise disguise, long delayTicks, Runnable action) {
        track(disguise, getServer().getScheduler().runTaskLater(this, () -> {
            if (isActive(disguise)) action.run();
        }, delayTicks));
    }

    void track(Disguise disguise, BukkitTask task) {
        disguise.tasks.removeIf(existing -> existing.isCancelled() || !getServer().getScheduler().isQueued(existing.getTaskId()));
        disguise.tasks.add(task);
    }

    /** Damage dealt by an ability: bypasses the melee override and is attributed to the player. */
    void dealDamage(LivingEntity victim, double amount, Entity source) {
        dealingPluginDamage = true;
        try {
            victim.damage(amount, source);
        } finally {
            dealingPluginDamage = false;
        }
    }

    /** Filters out the attacker and entities that cannot be hurt. */
    LivingEntity resolveVictim(Entity entity, Player attacker) {
        if (!(entity instanceof LivingEntity victim)) return null;
        if (victim.equals(attacker) || !victim.isValid() || victim.isDead()
                || victim.isInvulnerable() || victim instanceof ArmorStand) return null;
        if (victim instanceof Player player && player.getGameMode() == GameMode.SPECTATOR) return null;
        return victim;
    }

    LivingEntity aimTarget(Player player, double range, double raySize, boolean throughBlocks) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        Predicate<Entity> filter = entity -> resolveVictim(entity, player) != null;
        RayTraceResult result = throughBlocks
                ? player.getWorld().rayTraceEntities(eye, direction, range, raySize, filter)
                : player.getWorld().rayTrace(eye, direction, range, FluidCollisionMode.NEVER, true, raySize, filter);
        if (result == null || result.getHitEntity() == null) return null;
        return resolveVictim(result.getHitEntity(), player);
    }

    Set<LivingEntity> victimsAround(Player attacker, Location center, double radius) {
        Set<LivingEntity> victims = new LinkedHashSet<>();
        for (Entity entity : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (entity.getLocation().distanceSquared(center) > radius * radius) continue;
            LivingEntity victim = resolveVictim(entity, attacker);
            if (victim != null) victims.add(victim);
        }
        return victims;
    }

    // ----------------------------------------------------------- tab complete

    private static boolean isSupportedMob(EntityType type) {
        return type != EntityType.PLAYER && type != EntityType.ARMOR_STAND && type.isAlive() && type.isSpawnable();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> choices = new ArrayList<>();
        for (String keyword : List.of("off", "self")) {
            if (keyword.startsWith(prefix)) choices.add(keyword);
        }
        List<String> mobs = new ArrayList<>();
        for (EntityType type : EntityType.values()) {
            String name = type.name().toLowerCase(Locale.ROOT);
            if (isSupportedMob(type) && name.startsWith(prefix)) mobs.add(name);
        }
        mobs.sort(Comparator.naturalOrder());
        choices.addAll(mobs);
        return choices;
    }
}
