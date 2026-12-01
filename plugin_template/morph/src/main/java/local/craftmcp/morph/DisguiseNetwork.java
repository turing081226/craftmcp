package local.craftmcp.morph;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.EnumWrappers.ItemSlot;
import com.comphenix.protocol.wrappers.Pair;
import com.comphenix.protocol.wrappers.WrappedDataValue;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Packet-level disguise: other clients are told that the morphed player's own entity is a mob.
 *
 * <p>The player-spawn packet is replaced with a mob-spawn packet that keeps the same entity id and UUID,
 * so every later movement, rotation, swing, hurt and death packet for the player animates the mob model.
 * Because the client thinks the entity is that mob, it also uses the mob's hitbox for attacking it.
 * Player-only metadata, attributes and equipment are filtered so they cannot reach the mob.
 */
final class DisguiseNetwork {
    private static final ItemSlot[] SLOTS = {
            ItemSlot.MAINHAND, ItemSlot.OFFHAND, ItemSlot.FEET, ItemSlot.LEGS, ItemSlot.CHEST, ItemSlot.HEAD};
    /** Metadata indexes 0..14 belong to Entity and LivingEntity and are shared by players and mobs. */
    private static final int FIRST_SUBCLASS_INDEX = 15;
    private static final int SILENT_INDEX = 4;
    private static final byte INVISIBLE_FLAG = 0x20;
    private static final String SELF_TEAM = "mobmorph_self";
    /** The player's own inventory window; slots 5-8 are helmet, chestplate, leggings, boots. */
    private static final int PLAYER_INVENTORY_WINDOW = 0;
    private static final int FIRST_ARMOR_SLOT = 5;
    private static final int LAST_ARMOR_SLOT = 8;
    private static final AtomicInteger NEXT_FAKE_ID = new AtomicInteger(1_900_000_000);

    /** What observers should see for one disguised entity id. Read from netty threads. */
    private static final class View {
        final EntityType type;
        final boolean flipYaw;
        volatile List<Pair<ItemSlot, ItemStack>> equipment;
        volatile boolean selfInvisible;

        View(EntityType type, List<Pair<ItemSlot, ItemStack>> equipment) {
            this.type = type;
            this.flipYaw = type == EntityType.ENDER_DRAGON; // the dragon model faces backwards
            this.equipment = equipment;
        }
    }

    private final MobMorphPlugin plugin;
    private final ProtocolManager protocol;
    private final Map<Integer, View> views = new ConcurrentHashMap<>();
    private boolean rotationListenerRegistered;

    DisguiseNetwork(MobMorphPlugin plugin) {
        this.plugin = plugin;
        this.protocol = ProtocolLibrary.getProtocolManager();
        protocol.addPacketListener(new PacketAdapter(plugin, ListenerPriority.HIGH,
                PacketType.Play.Server.NAMED_ENTITY_SPAWN,
                PacketType.Play.Server.ENTITY_METADATA,
                PacketType.Play.Server.ENTITY_EQUIPMENT,
                PacketType.Play.Server.UPDATE_ATTRIBUTES) {
            @Override
            public void onPacketSending(PacketEvent event) {
                rewrite(event);
            }
        });
        protocol.addPacketListener(new PacketAdapter(plugin, ListenerPriority.HIGH,
                PacketType.Play.Server.WINDOW_ITEMS,
                PacketType.Play.Server.SET_SLOT) {
            @Override
            public void onPacketSending(PacketEvent event) {
                hideOwnArmor(event);
            }
        });
    }

    /**
     * While the self view is on, the player's own client is told their armor slots are empty, so no
     * armor floats around the mob in third-person view. The server still has the armor, so it keeps
     * protecting the player; only the picture on their own screen changes.
     */
    private void hideOwnArmor(PacketEvent event) {
        View view = views.get(event.getPlayer().getEntityId());
        if (view == null || !view.selfInvisible) return;
        PacketContainer packet = event.getPacket();
        if (packet.getIntegers().read(0) != PLAYER_INVENTORY_WINDOW) return;
        if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            int slot = packet.getIntegers().read(2);
            if (slot < FIRST_ARMOR_SLOT || slot > LAST_ARMOR_SLOT) return;
            PacketContainer copy = packet.shallowClone();
            copy.getItemModifier().write(0, new ItemStack(Material.AIR));
            event.setPacket(copy);
        } else {
            List<ItemStack> items = new ArrayList<>(packet.getItemListModifier().read(0));
            for (int slot = FIRST_ARMOR_SLOT; slot <= LAST_ARMOR_SLOT && slot < items.size(); slot++) {
                items.set(slot, new ItemStack(Material.AIR));
            }
            PacketContainer copy = packet.shallowClone();
            copy.getItemListModifier().write(0, items);
            event.setPacket(copy);
        }
    }

    void shutdown() {
        protocol.removePacketListeners(plugin);
    }

    // ----------------------------------------------------------- lifecycle

    void start(Player player, Disguise disguise) {
        View view = new View(disguise.type, equipmentFor(disguise.profile.weapon == null ? null : new ItemStack(disguise.profile.weapon)));
        if (view.flipYaw) ensureRotationListener();
        views.put(player.getEntityId(), view);
        respawnForObservers(player);
    }

    void stop(Player player, Disguise disguise) {
        destroySelfView(player, disguise);
        View view = views.remove(player.getEntityId());
        if (view != null && view.selfInvisible && player.isOnline()) {
            sendOwnFlags(player, false);
            player.updateInventory();
        }
        respawnForObservers(player);
    }

    /** Makes every observer forget the player and receive a fresh (rewritten) spawn. */
    private void respawnForObservers(Player player) {
        List<Player> observers = new ArrayList<>(player.getTrackedPlayers());
        for (Player observer : observers) observer.hideEntity(plugin, player);
        for (Player observer : observers) observer.showEntity(plugin, player);
    }

    // --------------------------------------------------------- rewriting

    private void rewrite(PacketEvent event) {
        PacketContainer packet = event.getPacket();
        int entityId = packet.getIntegers().read(0);
        View view = views.get(entityId);
        if (view == null) return;
        PacketType type = event.getPacketType();

        if (event.getPlayer().getEntityId() == entityId) {
            // The morphed player's own client: only hide their own model while the self view is on.
            if (type == PacketType.Play.Server.ENTITY_METADATA && view.selfInvisible) {
                event.setPacket(withInvisibleFlag(packet));
            }
            return;
        }

        if (type == PacketType.Play.Server.NAMED_ENTITY_SPAWN) {
            event.setPacket(mobSpawnPacket(packet, view));
            Player receiver = event.getPlayer();
            plugin.getServer().getScheduler().runTask(plugin, () -> afterSpawn(receiver, entityId));
        } else if (type == PacketType.Play.Server.ENTITY_METADATA) {
            List<WrappedDataValue> kept = new ArrayList<>();
            for (WrappedDataValue value : packet.getDataValueCollectionModifier().read(0)) {
                if (value.getIndex() < FIRST_SUBCLASS_INDEX && value.getIndex() != SILENT_INDEX) kept.add(value);
            }
            if (kept.isEmpty()) {
                event.setCancelled(true);
                return;
            }
            PacketContainer copy = packet.shallowClone();
            copy.getDataValueCollectionModifier().write(0, kept);
            event.setPacket(copy);
        } else if (type == PacketType.Play.Server.ENTITY_EQUIPMENT) {
            PacketContainer copy = packet.shallowClone();
            copy.getSlotStackPairLists().write(0, view.equipment);
            event.setPacket(copy);
        } else if (type == PacketType.Play.Server.UPDATE_ATTRIBUTES) {
            event.setCancelled(true); // player attributes do not exist on most mobs
        } else if (view.flipYaw) {
            PacketContainer copy = packet.shallowClone();
            copy.getBytes().write(0, (byte) (copy.getBytes().read(0) + 128));
            event.setPacket(copy);
        }
    }

    private static PacketContainer mobSpawnPacket(PacketContainer playerSpawn, View view) {
        byte yaw = playerSpawn.getBytes().read(0);
        byte pitch = playerSpawn.getBytes().read(1);
        if (view.flipYaw) yaw = (byte) (yaw + 128);
        PacketContainer spawn = new PacketContainer(PacketType.Play.Server.SPAWN_ENTITY);
        spawn.getIntegers()
                .write(0, playerSpawn.getIntegers().read(0))
                .write(1, 0).write(2, 0).write(3, 0).write(4, 0);
        spawn.getUUIDs().write(0, playerSpawn.getUUIDs().read(0));
        spawn.getEntityTypeModifier().write(0, view.type);
        spawn.getDoubles()
                .write(0, playerSpawn.getDoubles().read(0))
                .write(1, playerSpawn.getDoubles().read(1))
                .write(2, playerSpawn.getDoubles().read(2));
        spawn.getBytes().write(0, pitch).write(1, yaw).write(2, yaw);
        return spawn;
    }

    private static PacketContainer withInvisibleFlag(PacketContainer packet) {
        List<WrappedDataValue> values = new ArrayList<>();
        for (WrappedDataValue value : packet.getDataValueCollectionModifier().read(0)) {
            if (value.getIndex() == 0 && value.getValue() instanceof Byte flags) {
                values.add(new WrappedDataValue(0, serializer(Byte.class), (byte) (flags | INVISIBLE_FLAG)));
            } else {
                values.add(value);
            }
        }
        PacketContainer copy = packet.shallowClone();
        copy.getDataValueCollectionModifier().write(0, values);
        return copy;
    }

    /** Mob-only state the player-spawn packet cannot carry (held weapon, slime size). */
    private void afterSpawn(Player receiver, int entityId) {
        View view = views.get(entityId);
        if (view == null || !receiver.isOnline()) return;
        send(receiver, equipmentPacket(entityId, view.equipment));
        List<WrappedDataValue> extra = spawnData(view.type);
        if (!extra.isEmpty()) send(receiver, metadataPacket(entityId, extra));
    }

    private static List<WrappedDataValue> spawnData(EntityType type) {
        List<WrappedDataValue> values = new ArrayList<>();
        if (type == EntityType.SLIME || type == EntityType.MAGMA_CUBE) {
            values.add(new WrappedDataValue(16, serializer(Integer.class), 2));
        }
        return values;
    }

    private void ensureRotationListener() {
        if (rotationListenerRegistered) return;
        rotationListenerRegistered = true;
        protocol.addPacketListener(new PacketAdapter(plugin, ListenerPriority.HIGH,
                PacketType.Play.Server.ENTITY_LOOK,
                PacketType.Play.Server.REL_ENTITY_MOVE_LOOK,
                PacketType.Play.Server.ENTITY_TELEPORT,
                PacketType.Play.Server.ENTITY_HEAD_ROTATION) {
            @Override
            public void onPacketSending(PacketEvent event) {
                rewrite(event);
            }
        });
    }

    // ------------------------------------------------ visual state helpers

    /** Sends one mob metadata value (e.g. creeper swelling, ghast charging) to everyone seeing the mob. */
    void data(Player player, Disguise disguise, int index, Object value) {
        WrappedDataValue wrapped = new WrappedDataValue(index, serializer(value.getClass()), value);
        broadcast(player, disguise, id -> metadataPacket(id, List.of(wrapped)));
    }

    /** Sends an entity event (e.g. 4 = iron golem/ravager attack animation, 62 = warden sonic boom). */
    void entityEvent(Player player, Disguise disguise, byte status) {
        broadcast(player, disguise, id -> {
            PacketContainer packet = new PacketContainer(PacketType.Play.Server.ENTITY_STATUS);
            packet.getIntegers().write(0, id);
            packet.getBytes().write(0, status);
            return packet;
        });
    }

    /** Changes the item the mob holds for everyone seeing it; null restores the default weapon. */
    void mainHand(Player player, Disguise disguise, ItemStack item) {
        View view = views.get(player.getEntityId());
        if (view == null) return;
        ItemStack shown = item != null ? item
                : disguise.profile.weapon == null ? null : new ItemStack(disguise.profile.weapon);
        view.equipment = equipmentFor(shown);
        List<Pair<ItemSlot, ItemStack>> equipment = view.equipment;
        broadcast(player, disguise, id -> equipmentPacket(id, equipment));
    }

    private interface PacketFactory {
        PacketContainer create(int entityId);
    }

    private void broadcast(Player player, Disguise disguise, PacketFactory factory) {
        Collection<Player> observers = player.getTrackedPlayers();
        if (!observers.isEmpty()) {
            PacketContainer packet = factory.create(player.getEntityId());
            for (Player observer : observers) send(observer, packet);
        }
        if (disguise.selfViewId != 0) send(player, factory.create(disguise.selfViewId));
    }

    // ------------------------------------------------------------ self view

    /** Shows the player a client-only copy of their mob and hides their own player model. */
    void showSelfView(Player player, Disguise disguise) {
        View view = views.get(player.getEntityId());
        if (view == null) return;
        if (disguise.selfViewId == 0) {
            disguise.selfViewId = NEXT_FAKE_ID.incrementAndGet();
            disguise.selfViewUuid = UUID.randomUUID();
            Team team = selfTeam();
            if (team != null) team.addEntry(disguise.selfViewUuid.toString());
        }
        spawnSelfView(player, disguise, view);
        view.selfInvisible = true;
        sendOwnFlags(player, true);
        player.updateInventory(); // re-sent through hideOwnArmor
    }

    void hideSelfView(Player player, Disguise disguise) {
        destroySelfView(player, disguise);
        View view = views.get(player.getEntityId());
        if (view != null) view.selfInvisible = false;
        sendOwnFlags(player, false);
        player.updateInventory(); // shows the real armor again
    }

    /** Re-sends the copy, e.g. after a world change or respawn cleared the client's entities. */
    void resendSelfView(Player player, Disguise disguise) {
        View view = views.get(player.getEntityId());
        if (view != null && disguise.selfViewId != 0) spawnSelfView(player, disguise, view);
    }

    private void spawnSelfView(Player player, Disguise disguise, View view) {
        Location location = player.getLocation();
        byte yaw = angle(location.getYaw() + (view.flipYaw ? 180f : 0f));
        PacketContainer spawn = new PacketContainer(PacketType.Play.Server.SPAWN_ENTITY);
        spawn.getIntegers().write(0, disguise.selfViewId).write(1, 0).write(2, 0).write(3, 0).write(4, 0);
        spawn.getUUIDs().write(0, disguise.selfViewUuid);
        spawn.getEntityTypeModifier().write(0, view.type);
        spawn.getDoubles().write(0, location.getX()).write(1, location.getY()).write(2, location.getZ());
        spawn.getBytes().write(0, angle(location.getPitch())).write(1, yaw).write(2, yaw);
        send(player, spawn);
        send(player, equipmentPacket(disguise.selfViewId, view.equipment));
        List<WrappedDataValue> extra = new ArrayList<>(spawnData(view.type));
        extra.add(new WrappedDataValue(SILENT_INDEX, serializer(Boolean.class), true));
        send(player, metadataPacket(disguise.selfViewId, extra));
    }

    /** Moves the client-only copy to the player every tick. */
    void tickSelfView(Player player, Disguise disguise) {
        if (disguise.selfViewId == 0) return;
        View view = views.get(player.getEntityId());
        if (view == null) return;
        Location location = player.getLocation();
        byte yaw = angle(location.getYaw() + (view.flipYaw ? 180f : 0f));
        PacketContainer teleport = new PacketContainer(PacketType.Play.Server.ENTITY_TELEPORT);
        teleport.getIntegers().write(0, disguise.selfViewId);
        teleport.getDoubles().write(0, location.getX()).write(1, location.getY()).write(2, location.getZ());
        teleport.getBytes().write(0, yaw).write(1, angle(location.getPitch()));
        teleport.getBooleans().write(0, player.isOnGround());
        send(player, teleport);
        PacketContainer head = new PacketContainer(PacketType.Play.Server.ENTITY_HEAD_ROTATION);
        head.getIntegers().write(0, disguise.selfViewId);
        head.getBytes().write(0, yaw);
        send(player, head);
    }

    private void destroySelfView(Player player, Disguise disguise) {
        if (disguise.selfViewId == 0) return;
        PacketContainer destroy = new PacketContainer(PacketType.Play.Server.ENTITY_DESTROY);
        destroy.getIntLists().write(0, List.of(disguise.selfViewId));
        if (player.isOnline()) send(player, destroy);
        Team team = selfTeam();
        if (team != null && disguise.selfViewUuid != null) team.removeEntry(disguise.selfViewUuid.toString());
        disguise.selfViewId = 0;
        disguise.selfViewUuid = null;
    }

    /** Pushes the player's own entity flags to their client, with or without the invisible bit. */
    private void sendOwnFlags(Player player, boolean invisible) {
        if (!player.isOnline()) return;
        byte flags = 0;
        if (player.getFireTicks() > 0) flags |= 0x01;
        if (player.isSneaking()) flags |= 0x02;
        if (player.isSprinting()) flags |= 0x08;
        if (player.isSwimming()) flags |= 0x10;
        if (invisible || player.isInvisible()) flags |= INVISIBLE_FLAG;
        if (player.isGlowing()) flags |= 0x40;
        if (player.isGliding()) flags |= (byte) 0x80;
        send(player, metadataPacket(player.getEntityId(),
                List.of(new WrappedDataValue(0, serializer(Byte.class), flags))));
    }

    private Team selfTeam() {
        try {
            Scoreboard scoreboard = plugin.getServer().getScoreboardManager().getMainScoreboard();
            Team team = scoreboard.getTeam(SELF_TEAM);
            if (team == null) team = scoreboard.registerNewTeam(SELF_TEAM);
            // Without this the client-only mob would push its own player around.
            team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            return team;
        } catch (IllegalStateException | IllegalArgumentException exception) {
            return null;
        }
    }

    // ------------------------------------------------------------- packets

    private static List<Pair<ItemSlot, ItemStack>> equipmentFor(ItemStack mainHand) {
        List<Pair<ItemSlot, ItemStack>> list = new ArrayList<>();
        for (ItemSlot slot : SLOTS) {
            ItemStack item = slot == ItemSlot.MAINHAND && mainHand != null ? mainHand : new ItemStack(Material.AIR);
            list.add(new Pair<>(slot, item));
        }
        return List.copyOf(list);
    }

    private static PacketContainer equipmentPacket(int entityId, List<Pair<ItemSlot, ItemStack>> equipment) {
        PacketContainer packet = new PacketContainer(PacketType.Play.Server.ENTITY_EQUIPMENT);
        packet.getIntegers().write(0, entityId);
        packet.getSlotStackPairLists().write(0, equipment);
        return packet;
    }

    private static PacketContainer metadataPacket(int entityId, List<WrappedDataValue> values) {
        PacketContainer packet = new PacketContainer(PacketType.Play.Server.ENTITY_METADATA);
        packet.getIntegers().write(0, entityId);
        packet.getDataValueCollectionModifier().write(0, values);
        return packet;
    }

    private static WrappedDataWatcher.Serializer serializer(Class<?> type) {
        return WrappedDataWatcher.Registry.get(type);
    }

    private static byte angle(float degrees) {
        return (byte) Math.floor(degrees * 256.0f / 360.0f);
    }

    /** Sends without running listeners, so our own rewriting does not touch these packets. */
    private void send(Player receiver, PacketContainer packet) {
        protocol.sendServerPacket(receiver, packet, false);
    }
}
