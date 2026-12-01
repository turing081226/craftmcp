package local.craftmcp.morph;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.DragonFireball;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.EvokerFangs;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.LlamaSpit;
import org.bukkit.entity.Player;
import org.bukkit.entity.ShulkerBullet;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.Trident;
import org.bukkit.entity.WitherSkull;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionData;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** Vanilla-like melee and special attacks for each mob type. */
final class MobAbilities {
    /** Vanilla mobs attack at most once per 20 ticks. */
    private static final long MELEE_INTERVAL_MS = 1000L;

    // Mob metadata indexes (Minecraft 1.20.1).
    private static final int GHAST_CHARGING = 16;
    private static final int CREEPER_SWELL_DIR = 16;
    private static final int SPELL = 17;
    private static final int WITCH_DRINKING = 17;
    private static final int SHULKER_PEEK = 17;
    private static final int PUFF_STATE = 17;
    private static final int GUARDIAN_TARGET = 17;
    // Spell ids used by evokers/illusioners.
    private static final byte SPELL_NONE = 0;
    private static final byte SPELL_FANGS = 2;
    private static final byte SPELL_BLINDNESS = 5;
    // Entity events.
    private static final byte EVENT_ATTACK = 4;
    private static final byte EVENT_SONIC_BOOM = 62;

    private final MobMorphPlugin plugin;
    private final DisguiseNetwork network;

    MobAbilities(MobMorphPlugin plugin, DisguiseNetwork network) {
        this.plugin = plugin;
        this.network = network;
    }

    // ------------------------------------------------------------------ melee

    /** Damage of a left-click, based on the mob's attack damage and a vanilla-like attack cooldown. */
    double meleeDamage(Disguise disguise) {
        double base = disguise.profile.attackDamage;
        if (disguise.type == EntityType.IRON_GOLEM && base > 0) {
            base = base / 2.0 + random().nextInt((int) Math.max(1, base));
        }
        long now = System.currentTimeMillis();
        double charge = Math.min(1.0, (now - disguise.lastMeleeAt) / (double) MELEE_INTERVAL_MS);
        disguise.lastMeleeAt = now;
        return base * (0.2 + 0.8 * charge * charge);
    }

    /** On-hit effects of the mob's melee attack (poison, wither, golem toss, ...). */
    void onMeleeHit(Player attacker, Disguise disguise, LivingEntity target) {
        switch (disguise.type) {
            // These mobs have a dedicated attack animation instead of an arm swing.
            case IRON_GOLEM, RAVAGER, HOGLIN, ZOGLIN, WARDEN -> network.entityEvent(attacker, disguise, EVENT_ATTACK);
            default -> {
            }
        }
        int difficulty = attacker.getWorld().getDifficulty().getValue();
        Vector away = horizontalDirection(attacker.getLocation(), target.getLocation());
        Location at = attacker.getLocation();
        switch (disguise.type) {
            case CAVE_SPIDER -> {
                int seconds = difficulty == 2 ? 7 : difficulty == 3 ? 15 : 0;
                if (seconds > 0) target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, seconds * 20, 0));
            }
            case BEE -> {
                int seconds = difficulty == 2 ? 10 : difficulty == 3 ? 18 : 0;
                if (seconds > 0) target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, seconds * 20, 0));
                sound(at, Sound.ENTITY_BEE_STING, 1.0f, 1.0f);
            }
            case WITHER_SKELETON -> target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 200, 0));
            case ZOMBIE, HUSK, DROWNED, ZOMBIE_VILLAGER -> {
                if (disguise.type == EntityType.HUSK) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 140 * Math.max(1, difficulty), 0));
                }
                if (attacker.getFireTicks() > 0 && random().nextFloat() < difficulty * 0.3f) {
                    target.setFireTicks(Math.max(target.getFireTicks(), 2 * difficulty * 20));
                }
            }
            case IRON_GOLEM -> {
                pushLater(target, new Vector(0, 0.4, 0));
                sound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.0f, 1.0f);
            }
            case RAVAGER -> {
                pushLater(target, away.clone().multiply(0.9).setY(0.3));
                sound(at, Sound.ENTITY_RAVAGER_ATTACK, 1.0f, 1.0f);
            }
            case HOGLIN -> {
                pushLater(target, away.clone().multiply(0.6).setY(0.55));
                sound(at, Sound.ENTITY_HOGLIN_ATTACK, 1.0f, 1.0f);
            }
            case ZOGLIN -> {
                pushLater(target, away.clone().multiply(0.6).setY(0.55));
                sound(at, Sound.ENTITY_ZOGLIN_ATTACK, 1.0f, 1.0f);
            }
            case WARDEN -> sound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1.0f, 1.0f);
            case PHANTOM -> sound(at, Sound.ENTITY_PHANTOM_BITE, 1.0f, 1.0f);
            case PUFFERFISH -> target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
            default -> {
            }
        }
    }

    // -------------------------------------------------------------- abilities

    boolean hasAbility(EntityType type) {
        return MobTraits.primaryHelp(type) != null;
    }

    /** Called on F: switches which attack right-click fires. */
    void cycle(Player player, Disguise disguise) {
        if (MobTraits.secondaryHelp(disguise.type) == null) {
            disguise.selectedAbility = 0;
            actionBar(player, "Only attack: " + MobTraits.primaryHelp(disguise.type), NamedTextColor.GOLD);
            return;
        }
        disguise.selectedAbility = 1 - disguise.selectedAbility;
        actionBar(player, "Attack " + (disguise.selectedAbility + 1) + "/2: " + selectedHelp(disguise), NamedTextColor.GOLD);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 0.4f, 1.6f);
    }

    static String selectedHelp(Disguise disguise) {
        return disguise.selectedAbility == 1 ? MobTraits.secondaryHelp(disguise.type) : MobTraits.primaryHelp(disguise.type);
    }

    /** Called on right-click: fires the attack selected with F. */
    void use(Player player, Disguise disguise) {
        boolean secondary = disguise.selectedAbility == 1 && MobTraits.secondaryHelp(disguise.type) != null;
        String key = secondary ? "secondary" : "primary";
        if (disguise.busy) {
            actionBar(player, "Still using your last ability...", NamedTextColor.GRAY);
            return;
        }
        long now = System.currentTimeMillis();
        Long readyAt = disguise.readyAt.get(key);
        if (readyAt != null && now < readyAt) {
            actionBar(player, String.format(Locale.ROOT, "Ability ready in %.1fs", (readyAt - now) / 1000.0), NamedTextColor.GRAY);
            return;
        }
        long cooldown = secondary ? secondary(player, disguise) : primary(player, disguise);
        if (cooldown > 0) disguise.readyAt.put(key, now + cooldown);
    }

    /** Returns the cooldown in milliseconds, or 0 if nothing was done. */
    private long primary(Player p, Disguise d) {
        return switch (d.type) {
            case SKELETON, ILLUSIONER -> shootArrow(p, false, null);
            case STRAY -> shootArrow(p, false, new PotionEffect(PotionEffectType.SLOW, 600, 0));
            case PILLAGER, PIGLIN -> shootArrow(p, true, null);
            case DROWNED -> throwTrident(p);
            case BLAZE -> blazeBurst(p, d);
            case GHAST -> ghastFireball(p, d);
            case WITHER -> witherSkull(p, false);
            case ENDER_DRAGON -> dragonFireball(p);
            case SNOWMAN -> snowball(p);
            case LLAMA, TRADER_LLAMA -> llamaSpit(p);
            case WITCH -> witchThrow(p);
            case SHULKER -> shulkerBullet(p, d);
            case EVOKER -> evokerFangs(p, d, false);
            case ENDERMAN -> endermanTeleport(p);
            case WARDEN -> sonicBoom(p, d);
            case GUARDIAN -> guardianBeam(p, d, false);
            case ELDER_GUARDIAN -> guardianBeam(p, d, true);
            case CREEPER -> creeperIgnite(p, d);
            case GOAT -> goatRam(p, d);
            case CAMEL -> camelDash(p);
            case RAVAGER -> ravagerRoar(p);
            case PUFFERFISH -> pufferfishPuff(p, d);
            default -> 0L;
        };
    }

    private long secondary(Player p, Disguise d) {
        return switch (d.type) {
            case WITHER -> witherSkull(p, true);
            case ENDER_DRAGON -> dragonWings(p);
            case WITCH -> witchDrink(p, d);
            case EVOKER -> evokerFangs(p, d, true);
            case ELDER_GUARDIAN -> elderCurse(p);
            case ILLUSIONER -> illusionerBlind(p, d);
            default -> 0L;
        };
    }

    // ----------------------------------------------------------- projectiles

    private long shootArrow(Player p, boolean crossbow, PotionEffect tip) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Arrow arrow = p.getWorld().spawnArrow(eye.clone().add(dir.clone().multiply(0.6)), dir, 1.6f, 2.0f);
        arrow.setShooter(p);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        if (crossbow) arrow.setShotFromCrossbow(true);
        if (tip != null) arrow.addCustomEffect(tip, true);
        sound(p.getLocation(), crossbow ? Sound.ITEM_CROSSBOW_SHOOT : Sound.ENTITY_SKELETON_SHOOT, 1.0f, randomPitch());
        return 1500L;
    }

    private long throwTrident(Player p) {
        Trident trident = p.launchProjectile(Trident.class, p.getEyeLocation().getDirection().multiply(1.6));
        trident.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        sound(p.getLocation(), Sound.ENTITY_DROWNED_SHOOT, 1.0f, randomPitch());
        return 2000L;
    }

    private long blazeBurst(Player p, Disguise d) {
        for (int i = 0; i < 3; i++) {
            plugin.later(d, 1L + i * 6L, () -> {
                Player shooter = plugin.online(d);
                if (shooter == null) return;
                SmallFireball fireball = shooter.launchProjectile(SmallFireball.class);
                fireball.setIsIncendiary(griefing(shooter.getWorld()));
                Vector dir = shooter.getEyeLocation().getDirection();
                ThreadLocalRandom r = random();
                dir.add(new Vector(r.nextGaussian() * 0.04, r.nextGaussian() * 0.04, r.nextGaussian() * 0.04));
                fireball.setDirection(dir);
                sound(shooter.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1.0f, randomPitch());
            });
        }
        return 4000L;
    }

    private long ghastFireball(Player p, Disguise d) {
        network.data(p, d, GHAST_CHARGING, true);
        sound(p.getLocation(), Sound.ENTITY_GHAST_WARN, 2.0f, randomPitch());
        plugin.later(d, 10L, () -> {
            Player shooter = plugin.online(d);
            if (shooter == null) return;
            LargeFireball fireball = shooter.launchProjectile(LargeFireball.class);
            fireball.setYield(1.0f);
            fireball.setIsIncendiary(griefing(shooter.getWorld()));
            sound(shooter.getLocation(), Sound.ENTITY_GHAST_SHOOT, 2.0f, randomPitch());
        });
        plugin.later(d, 20L, () -> {
            Player shooter = plugin.online(d);
            if (shooter != null) network.data(shooter, d, GHAST_CHARGING, false);
        });
        return 3000L;
    }

    private long witherSkull(Player p, boolean blue) {
        WitherSkull skull = p.launchProjectile(WitherSkull.class);
        skull.setCharged(blue);
        sound(p.getLocation(), Sound.ENTITY_WITHER_SHOOT, 1.0f, randomPitch());
        return blue ? 4000L : 1000L;
    }

    private long dragonFireball(Player p) {
        p.launchProjectile(DragonFireball.class);
        sound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_SHOOT, 3.0f, 1.0f);
        return 3000L;
    }

    private long snowball(Player p) {
        p.launchProjectile(Snowball.class);
        sound(p.getLocation(), Sound.ENTITY_SNOW_GOLEM_SHOOT, 1.0f, randomPitch());
        return 1000L;
    }

    private long llamaSpit(Player p) {
        p.launchProjectile(LlamaSpit.class, p.getEyeLocation().getDirection().multiply(1.5));
        sound(p.getLocation(), Sound.ENTITY_LLAMA_SPIT, 1.0f, randomPitch());
        return 2000L;
    }

    private long witchThrow(Player p) {
        LivingEntity target = plugin.aimTarget(p, 16, 1.0, false);
        PotionType type = PotionType.INSTANT_DAMAGE;
        if (target != null) {
            double distance = target.getLocation().distance(p.getLocation());
            if (distance >= 8 && !target.hasPotionEffect(PotionEffectType.SLOW)) {
                type = PotionType.SLOWNESS;
            } else if (target.getHealth() >= 8 && !target.hasPotionEffect(PotionEffectType.POISON)) {
                type = PotionType.POISON;
            } else if (distance <= 3 && !target.hasPotionEffect(PotionEffectType.WEAKNESS) && random().nextFloat() < 0.25f) {
                type = PotionType.WEAKNESS;
            }
        }
        ThrownPotion potion = p.launchProjectile(ThrownPotion.class);
        potion.setItem(potionItem(Material.SPLASH_POTION, type));
        potion.setVelocity(p.getEyeLocation().getDirection().multiply(0.75).add(new Vector(0, 0.2, 0)));
        sound(p.getLocation(), Sound.ENTITY_WITCH_THROW, 1.0f, randomPitch());
        return 3000L;
    }

    private long witchDrink(Player p, Disguise d) {
        if (p.getHealth() >= maxHealth(p)) {
            actionBar(p, "You are already at full health.", NamedTextColor.GRAY);
            return 0L;
        }
        network.mainHand(p, d, potionItem(Material.POTION, PotionType.INSTANT_HEAL));
        network.data(p, d, WITCH_DRINKING, true);
        sound(p.getLocation(), Sound.ENTITY_WITCH_DRINK, 1.0f, randomPitch());
        d.busy = true;
        plugin.later(d, 32L, () -> {
            d.busy = false;
            Player drinker = plugin.online(d);
            if (drinker == null) return;
            drinker.addPotionEffect(new PotionEffect(PotionEffectType.HEAL, 1, 0));
            network.data(drinker, d, WITCH_DRINKING, false);
            network.mainHand(drinker, d, null);
            sound(drinker.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.0f);
        });
        return 4000L;
    }

    private long shulkerBullet(Player p, Disguise d) {
        LivingEntity target = plugin.aimTarget(p, 16, 1.5, false);
        if (target == null) {
            actionBar(p, "Aim at a target within 16 blocks.", NamedTextColor.RED);
            return 0L;
        }
        ShulkerBullet bullet = p.launchProjectile(ShulkerBullet.class);
        bullet.setTarget(target);
        network.data(p, d, SHULKER_PEEK, (byte) 100);
        plugin.later(d, 30L, () -> {
            Player shulker = plugin.online(d);
            if (shulker != null) network.data(shulker, d, SHULKER_PEEK, (byte) 0);
        });
        sound(p.getLocation(), Sound.ENTITY_SHULKER_SHOOT, 2.0f, randomPitch());
        return 2000L;
    }

    // ------------------------------------------------------------ spellcasting

    private long evokerFangs(Player p, Disguise d, boolean circle) {
        castSpell(p, d, SPELL_FANGS);
        Location base = p.getLocation();
        Vector facing = base.getDirection().setY(0);
        if (facing.lengthSquared() < 1.0E-4) facing = new Vector(0, 0, 1);
        facing.normalize();
        double angle = Math.atan2(facing.getZ(), facing.getX());
        if (circle) {
            for (int i = 0; i < 5; i++) {
                double a = angle + i * Math.PI * 2.0 / 5.0;
                spawnFang(p, d, base.getX() + Math.cos(a) * 1.5, base.getZ() + Math.sin(a) * 1.5, base.getY(), 0);
            }
            for (int i = 0; i < 8; i++) {
                double a = angle + i * Math.PI * 2.0 / 8.0 + 1.2566370614359172;
                spawnFang(p, d, base.getX() + Math.cos(a) * 2.5, base.getZ() + Math.sin(a) * 2.5, base.getY(), 3);
            }
        } else {
            for (int i = 0; i < 16; i++) {
                double distance = 1.25 * (i + 1);
                spawnFang(p, d, base.getX() + facing.getX() * distance, base.getZ() + facing.getZ() * distance, base.getY(), i);
            }
        }
        sound(base, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 1.0f, 1.0f);
        sound(base, Sound.ENTITY_EVOKER_CAST_SPELL, 1.0f, 1.0f);
        return 2500L;
    }

    private void spawnFang(Player p, Disguise d, double x, double z, double y, int delayTicks) {
        World world = p.getWorld();
        plugin.later(d, Math.max(1, delayTicks), () -> {
            Player owner = plugin.online(d);
            if (owner == null) return;
            Location ground = groundAt(world, x, y, z);
            if (ground == null) return;
            world.spawn(ground, EvokerFangs.class, fangs -> fangs.setOwner(owner));
        });
    }

    private long illusionerBlind(Player p, Disguise d) {
        LivingEntity target = plugin.aimTarget(p, 16, 1.0, false);
        if (target == null) {
            actionBar(p, "Aim at a target within 16 blocks.", NamedTextColor.RED);
            return 0L;
        }
        castSpell(p, d, SPELL_BLINDNESS);
        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 400, 0));
        sound(p.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1.0f, 1.0f);
        return 6000L;
    }

    /** Raises the illager's arms with spell particles for one second. */
    private void castSpell(Player p, Disguise d, byte spell) {
        network.data(p, d, SPELL, spell);
        plugin.later(d, 20L, () -> {
            Player caster = plugin.online(d);
            if (caster != null) network.data(caster, d, SPELL, SPELL_NONE);
        });
    }

    // ------------------------------------------------------------- movement

    private long endermanTeleport(Player p) {
        RayTraceResult hit = p.rayTraceBlocks(32, FluidCollisionMode.NEVER);
        Location destination = null;
        if (hit != null && hit.getHitBlock() != null && hit.getHitBlockFace() != null) {
            destination = standableNear(hit.getHitBlock().getRelative(hit.getHitBlockFace()));
        }
        if (destination == null) {
            actionBar(p, "No safe spot to teleport to (look at a block within 32 blocks).", NamedTextColor.RED);
            return 0L;
        }
        Location from = p.getLocation();
        destination.setYaw(from.getYaw());
        destination.setPitch(from.getPitch());
        World world = p.getWorld();
        world.spawnParticle(Particle.PORTAL, from.clone().add(0, 1, 0), 40, 0.4, 0.9, 0.4, 0.3);
        sound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
        p.teleport(destination);
        p.setFallDistance(0f);
        world.spawnParticle(Particle.PORTAL, destination.clone().add(0, 1, 0), 40, 0.4, 0.9, 0.4, 0.3);
        sound(destination, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
        return 1500L;
    }

    private long goatRam(Player p, Disguise d) {
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1.0E-4) return 0L;
        dir.normalize();
        p.setVelocity(dir.clone().multiply(1.3).setY(0.15));
        sound(p.getLocation(), Sound.ENTITY_GOAT_PREPARE_RAM, 1.0f, 1.0f);
        d.busy = true;
        BukkitRunnable runnable = new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                Player rammer = plugin.online(d);
                if (rammer == null) {
                    cancel();
                    return;
                }
                for (LivingEntity victim : plugin.victimsAround(rammer, rammer.getLocation(), 1.6)) {
                    plugin.dealDamage(victim, 2.0, rammer);
                    pushLater(victim, dir.clone().multiply(2.0).setY(0.5));
                    sound(rammer.getLocation(), Sound.ENTITY_GOAT_RAM_IMPACT, 1.0f, 1.0f);
                    d.busy = false;
                    cancel();
                    return;
                }
                if (++ticks >= 15) {
                    d.busy = false;
                    cancel();
                }
            }
        };
        plugin.track(d, runnable.runTaskTimer(plugin, 1L, 1L));
        return 3000L;
    }

    private long camelDash(Player p) {
        if (!p.isOnGround()) {
            actionBar(p, "You need to be on the ground to dash.", NamedTextColor.GRAY);
            return 0L;
        }
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1.0E-4) return 0L;
        p.setVelocity(dir.normalize().multiply(1.6).setY(0.55));
        sound(p.getLocation(), Sound.ENTITY_CAMEL_DASH, 1.0f, 1.0f);
        return 2750L;
    }

    // ------------------------------------------------------------ area attacks

    private long ravagerRoar(Player p) {
        Location center = p.getLocation();
        for (LivingEntity victim : plugin.victimsAround(p, center, 4.0)) {
            plugin.dealDamage(victim, 6.0, p);
            pushLater(victim, horizontalDirection(center, victim.getLocation()).multiply(1.2).setY(0.3));
        }
        World world = p.getWorld();
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI * 2 / 24;
            world.spawnParticle(Particle.EXPLOSION_NORMAL, center.clone().add(Math.cos(a) * 2.5, 0.6, Math.sin(a) * 2.5), 1, 0, 0, 0, 0.05);
        }
        sound(center, Sound.ENTITY_RAVAGER_ROAR, 1.0f, 1.0f);
        return 4000L;
    }

    private long dragonWings(Player p) {
        Location center = p.getLocation();
        for (LivingEntity victim : plugin.victimsAround(p, center, 5.0)) {
            plugin.dealDamage(victim, 5.0, p);
            pushLater(victim, horizontalDirection(center, victim.getLocation()).multiply(1.6).setY(0.4));
        }
        p.getWorld().spawnParticle(Particle.CLOUD, center.clone().add(0, 1, 0), 40, 2.5, 0.5, 2.5, 0.05);
        sound(center, Sound.ENTITY_ENDER_DRAGON_FLAP, 5.0f, 0.8f);
        sound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 3.0f, 1.0f);
        return 2000L;
    }

    private long pufferfishPuff(Player p, Disguise d) {
        network.data(p, d, PUFF_STATE, 2);
        plugin.later(d, 60L, () -> {
            Player owner = plugin.online(d);
            if (owner == null) return;
            network.data(owner, d, PUFF_STATE, 0);
            sound(owner.getLocation(), Sound.ENTITY_PUFFER_FISH_BLOW_OUT, 1.0f, 1.0f);
        });
        sound(p.getLocation(), Sound.ENTITY_PUFFER_FISH_BLOW_UP, 1.0f, 1.0f);
        for (LivingEntity victim : plugin.victimsAround(p, p.getLocation(), 2.0)) {
            plugin.dealDamage(victim, 3.0, p);
            victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 120, 0));
        }
        return 3000L;
    }

    private long elderCurse(Player p) {
        int cursed = 0;
        for (Player other : p.getWorld().getPlayers()) {
            if (other.equals(p) || other.getGameMode() == GameMode.CREATIVE || other.getGameMode() == GameMode.SPECTATOR) continue;
            if (other.getLocation().distanceSquared(p.getLocation()) > 50 * 50) continue;
            other.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_DIGGING, 6000, 2));
            other.spawnParticle(Particle.MOB_APPEARANCE, other.getLocation(), 1);
            other.playSound(other.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 1.0f, 1.0f);
            cursed++;
        }
        actionBar(p, cursed == 0 ? "No players within 50 blocks." : "Cursed " + cursed + " player(s).", NamedTextColor.AQUA);
        return cursed == 0 ? 0L : 30000L;
    }

    // ------------------------------------------------------- charged attacks

    private long sonicBoom(Player p, Disguise d) {
        d.busy = true;
        network.entityEvent(p, d, EVENT_SONIC_BOOM); // the warden's chest-glow charge animation
        sound(p.getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 3.0f, 1.0f);
        plugin.later(d, 34L, () -> {
            d.busy = false;
            Player warden = plugin.online(d);
            if (warden == null) return;
            Location eye = warden.getEyeLocation();
            Vector dir = eye.getDirection().normalize();
            // Like the real warden, the sonic boom ignores blocks.
            RayTraceResult result = warden.getWorld().rayTraceEntities(eye, dir, 15, 0.6,
                    entity -> plugin.resolveVictim(entity, warden) != null);
            double length = result == null ? 15 : result.getHitPosition().distance(eye.toVector());
            for (double step = 1; step <= length; step += 1) {
                warden.getWorld().spawnParticle(Particle.SONIC_BOOM, eye.clone().add(dir.clone().multiply(step)), 1, 0, 0, 0, 0);
            }
            sound(warden.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 3.0f, 1.0f);
            if (result != null && result.getHitEntity() != null) {
                LivingEntity target = plugin.resolveVictim(result.getHitEntity(), warden);
                if (target != null) {
                    plugin.dealDamage(target, 10.0, warden);
                    pushLater(target, dir.clone().setY(0).multiply(2.5).setY(0.5));
                }
            }
        });
        return 34L * 50L + 2000L;
    }

    private long guardianBeam(Player p, Disguise d, boolean elder) {
        LivingEntity target = plugin.aimTarget(p, 16, 0.6, false);
        if (target == null) {
            actionBar(p, "Aim at a target within 16 blocks.", NamedTextColor.RED);
            return 0L;
        }
        int chargeTicks = elder ? 60 : 80;
        double damage = (elder ? 8.0 : 6.0) + 1.0;
        d.busy = true;
        network.data(p, d, GUARDIAN_TARGET, target.getEntityId()); // the real guardian laser, drawn by clients
        sound(p.getLocation(), Sound.ENTITY_GUARDIAN_ATTACK, 1.0f, 1.0f);
        BukkitRunnable runnable = new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                Player guardian = plugin.online(d);
                if (guardian == null) {
                    cancel();
                    return;
                }
                if (!target.isValid() || target.isDead() || !target.getWorld().equals(guardian.getWorld())
                        || target.getLocation().distanceSquared(guardian.getLocation()) > 20 * 20
                        || !guardian.hasLineOfSight(target)) {
                    d.busy = false;
                    network.data(guardian, d, GUARDIAN_TARGET, 0);
                    actionBar(guardian, "The beam was broken.", NamedTextColor.GRAY);
                    cancel();
                    return;
                }
                ticks++;
                if (ticks % 4 == 0) drawBeam(guardian.getEyeLocation(), target.getEyeLocation(), ticks / (double) chargeTicks);
                if (ticks >= chargeTicks) {
                    d.busy = false;
                    network.data(guardian, d, GUARDIAN_TARGET, 0);
                    plugin.dealDamage(target, damage, guardian);
                    cancel();
                }
            }
        };
        plugin.track(d, runnable.runTaskTimer(plugin, 1L, 1L));
        return chargeTicks * 50L + 1000L;
    }

    private void drawBeam(Location from, Location to, double progress) {
        Vector line = to.toVector().subtract(from.toVector());
        double length = line.length();
        if (length < 0.01) return;
        line.normalize();
        int red = (int) (40 + 215 * progress);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(Math.min(255, red), 200, Math.max(0, 255 - red)), 0.8f);
        for (double step = 0.8; step < length; step += 0.6) {
            from.getWorld().spawnParticle(Particle.REDSTONE, from.clone().add(line.clone().multiply(step)), 1, 0, 0, 0, 0, dust);
        }
    }

    private long creeperIgnite(Player p, Disguise d) {
        // Clients swell the creeper model themselves while the swell direction is 1 (30 ticks, like vanilla).
        network.data(p, d, CREEPER_SWELL_DIR, 1);
        sound(p.getLocation(), Sound.ENTITY_CREEPER_PRIMED, 1.0f, 0.5f);
        d.busy = true;
        plugin.later(d, 30L, () -> {
            d.busy = false;
            Player creeper = plugin.online(d);
            if (creeper == null) return;
            network.data(creeper, d, CREEPER_SWELL_DIR, -1);
            World world = creeper.getWorld();
            // The player is the explosion source, so they are not hurt by their own blast.
            world.createExplosion(creeper.getLocation(), 3.0f, false, griefing(world), creeper);
        });
        return 3000L;
    }

    // ---------------------------------------------------------------- helpers

    private void pushLater(LivingEntity target, Vector push) {
        // Applied a tick later so vanilla knockback from the hit does not overwrite it.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!target.isValid()) return;
            AttributeInstance resistance = target.getAttribute(Attribute.GENERIC_KNOCKBACK_RESISTANCE);
            double scale = resistance == null ? 1.0 : Math.max(0.0, 1.0 - resistance.getValue());
            if (scale > 0) target.setVelocity(target.getVelocity().add(push.clone().multiply(scale)));
        });
    }

    private static Vector horizontalDirection(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 1.0E-4) v = from.getDirection().setY(0);
        if (v.lengthSquared() < 1.0E-4) return new Vector(0, 0, 0);
        return v.normalize();
    }

    private static Location groundAt(World world, double x, double y, double z) {
        int top = (int) Math.floor(y) + 2;
        for (int by = top; by >= top - 6; by--) {
            Block block = world.getBlockAt((int) Math.floor(x), by, (int) Math.floor(z));
            if (block.isPassable() && !block.getRelative(BlockFace.DOWN).isPassable()) {
                return new Location(world, x, by, z);
            }
        }
        return null;
    }

    private static Location standableNear(Block start) {
        for (int down = 0; down <= 4; down++) {
            Block feet = start.getRelative(0, -down, 0);
            if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(BlockFace.UP).isPassable()
                    && !feet.getRelative(BlockFace.DOWN).isPassable()) {
                return feet.getLocation().add(0.5, 0, 0.5);
            }
        }
        return null;
    }

    private static ItemStack potionItem(Material material, PotionType type) {
        ItemStack item = new ItemStack(material);
        PotionMeta meta = (PotionMeta) item.getItemMeta();
        meta.setBasePotionData(new PotionData(type));
        item.setItemMeta(meta);
        return item;
    }

    private static double maxHealth(Player p) {
        AttributeInstance attribute = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        return attribute == null ? 20.0 : attribute.getValue();
    }

    static boolean griefing(World world) {
        Boolean value = world.getGameRuleValue(GameRule.MOB_GRIEFING);
        return value == null || value;
    }

    private static void sound(Location at, Sound sound, float volume, float pitch) {
        at.getWorld().playSound(at, sound, SoundCategory.HOSTILE, volume, pitch);
    }

    private static float randomPitch() {
        return 1.0f / (random().nextFloat() * 0.4f + 0.8f);
    }

    private static ThreadLocalRandom random() {
        return ThreadLocalRandom.current();
    }

    static void actionBar(Player player, String message, NamedTextColor color) {
        player.sendActionBar(Component.text(message, color));
    }
}
