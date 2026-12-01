package local.craftmcp.wildbound;

import local.craftmcp.wildbound.achievement.AchievementService;
import local.craftmcp.wildbound.attribute.AttributeService;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.attribute.StatService;
import local.craftmcp.wildbound.command.AdminCommand;
import local.craftmcp.wildbound.command.Commands;
import local.craftmcp.wildbound.config.ConfigManager;
import local.craftmcp.wildbound.core.Combat;
import local.craftmcp.wildbound.core.CustomItems;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Keys;
import local.craftmcp.wildbound.core.TempEntities;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.discovery.DiscoveryService;
import local.craftmcp.wildbound.economy.AuctionService;
import local.craftmcp.wildbound.economy.EconomyService;
import local.craftmcp.wildbound.economy.MailboxService;
import local.craftmcp.wildbound.economy.MarketService;
import local.craftmcp.wildbound.economy.TradeService;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.gui.MenuListener;
import local.craftmcp.wildbound.guild.GuildService;
import local.craftmcp.wildbound.guild.GuildStorageListener;
import local.craftmcp.wildbound.listener.ActivityListener;
import local.craftmcp.wildbound.listener.CastingListener;
import local.craftmcp.wildbound.listener.CombatListener;
import local.craftmcp.wildbound.listener.PerkListener;
import local.craftmcp.wildbound.listener.WorldTask;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.npc.NpcService;
import local.craftmcp.wildbound.player.HudService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.player.ProfileService;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.Leveling;
import local.craftmcp.wildbound.progression.ProgressionService;
import local.craftmcp.wildbound.progression.RewardService;
import local.craftmcp.wildbound.quest.QuestService;
import local.craftmcp.wildbound.reputation.ReputationService;
import local.craftmcp.wildbound.skill.SkillEffects;
import local.craftmcp.wildbound.skill.SkillService;
import local.craftmcp.wildbound.stats.LeaderboardService;
import local.craftmcp.wildbound.storage.Database;
import local.craftmcp.wildbound.trait.TraitService;
import local.craftmcp.wildbound.worldevent.WorldEventService;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.logging.Level;

/**
 * Wildbound entry point. Wires every service (see {@link WB}), registers listeners, commands and
 * scheduled tasks, and performs an orderly, blocking save on shutdown.
 */
public final class WildboundPlugin extends JavaPlugin {
    private CombatListener combatListener;
    private WorldTask worldTask;
    private MenuListener menuListener;
    private boolean started;

    @Override
    public void onEnable() {
        long t0 = System.currentTimeMillis();
        WB.plugin = this;
        Keys.init(this);
        WB.config = new ConfigManager(this);
        WB.config.loadAll();

        // ---- storage ----
        YamlConfiguration cfg = WB.config.get("config.yml");
        File dbFile = new File(getDataFolder(), cfg.getString("storage.file", "wildbound.db"));
        if (cfg.getBoolean("storage.backup-on-start", true)) {
            File b = Database.backupFile(dbFile, new File(getDataFolder(), "backups"), cfg.getInt("storage.keep-backups", 10), getLogger());
            if (b != null) getLogger().info("Database backup: " + b.getName());
        }
        WB.db = new Database(dbFile, getLogger());
        try {
            WB.db.open();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Could not open the Wildbound database - disabling to protect player data", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // ---- services ----
        WB.items = new CustomItems();
        WB.profiles = new ProfileService(WB.db);
        WB.leveling = new Leveling();
        WB.stats = new StatService(new StatCalculator());
        WB.attributes = new AttributeService(WB.stats);
        WB.progression = new ProgressionService(WB.leveling);
        WB.activity = new ActivityService();
        WB.rewards = new RewardService();
        WB.professions = new ProfessionService();
        WB.traits = new TraitService();
        WB.skills = new SkillService();
        WB.magic = new MagicService();
        WB.quests = new QuestService();
        WB.achievements = new AchievementService();
        WB.discoveries = new DiscoveryService();
        WB.reputation = new ReputationService();
        WB.economy = new EconomyService(EconomyService.dbLedger());
        WB.mailbox = new MailboxService();
        WB.market = new MarketService();
        WB.auction = new AuctionService();
        WB.trade = new TradeService();
        WB.npcs = new NpcService();
        WB.guilds = new GuildService();
        WB.events = new WorldEventService();
        WB.leaderboard = new LeaderboardService();
        WB.hud = new HudService();
        WB.prompts = new ChatPrompt();

        StatCalculator calc = WB.stats.calculator();
        calc.addSource(WB.professions);
        calc.addSource(WB.traits);
        calc.addSource(WB.skills);
        calc.addSource(WB.guilds);

        WB.activity.subscribe(WB.professions);
        WB.activity.subscribe(WB.quests);
        WB.activity.subscribe(WB.guilds);
        WB.activity.subscribe(WB.events);

        reloadContent();

        // ---- persistent server state ----
        WB.market.loadFromDb();
        WB.auction.loadFromDb();
        WB.guilds.loadFromDb();
        WB.npcs.loadState();

        // ---- profile lifecycle ----
        combatListener = new CombatListener();
        worldTask = new WorldTask(combatListener);
        menuListener = new MenuListener();
        WB.profiles.addHook(new ProfileService.ProfileHook() {
            @Override
            public void onLoad(Player p, PlayerProfile prof) {
                onProfileLoad(p, prof);
            }

            @Override
            public void onUnload(Player p, PlayerProfile prof) {
                onProfileUnload(p, prof);
            }
        });

        // ---- listeners ----
        local.craftmcp.wildbound.listener.HiddenDiscoveryListener hidden = new local.craftmcp.wildbound.listener.HiddenDiscoveryListener();
        WB.activity.subscribe(hidden);
        Listener[] listeners = {WB.profiles, menuListener, WB.prompts, WB.trade, WB.npcs, WB.events, new GuildStorageListener(),
                new ActivityListener(), combatListener, new PerkListener(), new CastingListener(), hidden};
        for (Listener l : listeners) getServer().getPluginManager().registerEvents(l, this);

        // ---- commands ----
        Commands player = new Commands();
        for (String c : new String[]{"menu", "profile", "stats", "skills", "cast", "spells", "profession", "traits", "quests", "quest", "journal",
                "achievements", "reputation", "balance", "pay", "mail", "market", "auction", "trade", "guild", "leaderboard", "settings"}) {
            register(c, player);
        }
        register("rpg", new AdminCommand());

        // ---- tasks ----
        int autosave = Math.max(30, cfg.getInt("storage.autosave-seconds", 180));
        Bukkit.getScheduler().runTaskTimer(this, WB.hud::tick, 20, 10);
        Bukkit.getScheduler().runTaskTimer(this, WB.magic::regenTick, 20, 10);
        Bukkit.getScheduler().runTaskTimer(this, WB.activity::tick, 20, 20);
        Bukkit.getScheduler().runTaskTimer(this, WB.events::tick, 40, 20);
        Bukkit.getScheduler().runTaskTimer(this, worldTask, 40, 40);
        Bukkit.getScheduler().runTaskTimer(this, WB.quests::expiryTick, 600, 600);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            WB.market.expiryTick();
            WB.auction.expiryTick();
        }, 200, 1200);
        Bukkit.getScheduler().runTaskTimer(this, WB.profiles::saveAll, autosave * 20L, autosave * 20L);
        Bukkit.getScheduler().runTaskTimer(this, WB.guilds::saveDirty, 600, 600);
        Bukkit.getScheduler().runTaskTimer(this, WB.leaderboard::refresh, 100, 1200);
        Bukkit.getScheduler().runTaskTimer(this, WB.reputation::decayTick, 12000, 12000);
        Bukkit.getScheduler().runTaskTimer(this, WB.npcs::ensureAll, 100, 100);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            int strays = WB.events.cleanupStrays();
            WB.npcs.ensureAll();
            strays += WB.npcs.cleanupStrays();
            if (strays > 0) getLogger().info("Removed " + strays + " stray Wildbound entities");
        }, 20);

        // players already online (e.g. /reload)
        for (Player p : Bukkit.getOnlinePlayers()) WB.profiles.attach(p);
        started = true;
        getLogger().info("Wildbound enabled in " + (System.currentTimeMillis() - t0) + " ms - schema v" + WB.db.schemaVersion()
                + ", professions " + WB.professions.defs().size() + ", skills " + WB.skills.defs().size() + ", spells " + WB.magic.defs().size()
                + ", quests " + WB.quests.defs().size() + ", achievements " + WB.achievements.defs().size() + ", npcs " + WB.npcs.defs().size()
                + ", events " + WB.events.defs().size());
    }

    private void register(String name, TabExecutor exec) {
        PluginCommand c = getCommand(name);
        if (c == null) {
            getLogger().warning("Command not declared in plugin.yml: " + name);
            return;
        }
        c.setExecutor(exec);
        c.setTabCompleter(exec);
    }

    /** (Re)loads every data-driven definition from the YAML files. */
    public void reloadContent() {
        WB.config.loadAll();
        YamlConfiguration cfg = WB.config.get("config.yml");
        Text.PREFIX = cfg.getString("messages.prefix", Text.PREFIX);
        Fx.particleMultiplier = cfg.getDouble("effects.particle-multiplier", 1.0);
        Combat.pvpAbilities = cfg.getBoolean("combat.pvp-abilities", false);
        Combat.protectVillagers = cfg.getBoolean("combat.protect-villagers-from-abilities", true);
        WB.economy.startingGold = cfg.getLong("economy.starting-gold", WB.config.get("economy.yml").getLong("starting-gold", 100));
        WB.progression.broadcastEvery = cfg.getInt("messages.broadcast-level-every", 10);

        YamlConfiguration exp = WB.config.get("experience.yml");
        ConfigurationSection lvl = exp.getConfigurationSection("level");
        if (lvl != null) {
            WB.leveling.base = lvl.getDouble("base", 60);
            WB.leveling.exponent = lvl.getDouble("exponent", 1.55);
            WB.leveling.linear = lvl.getDouble("linear", 0);
            WB.leveling.maxLevel = lvl.getInt("max-level", 100);
            WB.leveling.attributePointsPerLevel = lvl.getInt("attribute-points-per-level", 3);
            WB.leveling.skillPointEvery = lvl.getInt("skill-point-every", 2);
            WB.progression.globalMultiplier = lvl.getDouble("global-multiplier", 1.0);
        }
        YamlConfiguration prof = WB.config.get("proficiencies.yml");
        WB.leveling.profBase = prof.getDouble("curve.base", 40);
        WB.leveling.profExponent = prof.getDouble("curve.exponent", 1.5);
        WB.leveling.profMaxLevel = prof.getInt("curve.max-level", 50);
        WB.activity.load(exp);

        WB.stats.calculator().load(WB.config.get("attributes.yml"));
        WB.professions.load(WB.config.get("professions.yml"));
        WB.traits.load(WB.config.get("traits.yml"));
        WB.skills.load(WB.config.get("skills.yml"));
        WB.magic.load(WB.config.get("magic.yml"));
        WB.quests.load(WB.config.get("quests.yml"));
        WB.achievements.load(WB.config.get("achievements.yml"));
        WB.discoveries.load(WB.config.get("discoveries.yml"));
        WB.reputation.load(cfg.getConfigurationSection("reputation"));
        YamlConfiguration eco = WB.config.get("economy.yml");
        WB.market.load(eco.getConfigurationSection("market"));
        WB.auction.load(eco.getConfigurationSection("auction"));
        WB.trade.load(eco.getConfigurationSection("trade"));
        WB.npcs.load(WB.config.get("npcs.yml"));
        WB.guilds.load(WB.config.get("guilds.yml"));
        WB.events.load(WB.config.get("world-events.yml"));
        validate();
        if (started) WB.stats.invalidateAll();
    }

    /** Cross-reference validation so typos in YAML are reported instead of failing silently. */
    private void validate() {
        for (ProfessionService.Def d : WB.professions.defs().values()) {
            for (String s : d.unlockSkills) if (WB.skills.def(s) == null) WB.config.warn("professions.yml: " + d.id + " unlocks unknown skill " + s);
            for (String s : d.unlockSpells) if (WB.magic.def(s) == null) WB.config.warn("professions.yml: " + d.id + " unlocks unknown spell " + s);
        }
        WB.quests.defs().values().forEach(q -> {
            if (q.giver != null && WB.npcs.def(q.giver) == null) WB.config.warn("quests.yml: " + q.id + " giver npc not found: " + q.giver);
            if (q.turnIn != null && WB.npcs.def(q.turnIn) == null) WB.config.warn("quests.yml: " + q.id + " turn-in npc not found: " + q.turnIn);
            for (String s : q.reward.skills) if (WB.skills.def(s) == null) WB.config.warn("quests.yml: " + q.id + " rewards unknown skill " + s);
            for (String s : q.reward.spells) if (WB.magic.def(s) == null) WB.config.warn("quests.yml: " + q.id + " rewards unknown spell " + s);
        });
        WB.npcs.defs().values().forEach(n -> n.teaches.forEach(t -> {
            boolean ok = t.kind().equals("spell") ? WB.magic.def(t.id()) != null : WB.skills.def(t.id()) != null;
            if (!ok) WB.config.warn("npcs.yml: " + n.id + " teaches unknown " + t.kind() + " " + t.id());
        }));
    }

    private void onProfileLoad(Player p, PlayerProfile prof) {
        boolean fresh = prof.totalXp == 0 && prof.stat("joins") == 0;
        prof.addStat("joins", 1);
        if (prof.stat("alive_since") == 0) prof.stats.put("alive_since", System.currentTimeMillis());
        if (fresh && prof.gold == 0 && WB.economy.startingGold > 0) WB.economy.deposit(prof, WB.economy.startingGold, "starting-gold");
        WB.guilds.validate(prof);
        WB.stats.invalidate(prof);
        if (fresh) prof.mana = WB.magic.maxMana(prof);
        WB.quests.refreshBoards(prof);
        WB.activity.touch(p);
        WB.activity.markDirty(prof.uuid);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            WB.mailbox.claimGold(p);
            if (fresh) {
                Text.title(p, "&6Wildbound", "&e당신만의 이야기가 시작됩니다");
                Text.send(p, "&e환영합니다! &f/menu&e로 캐릭터, 퀘스트, 직업을 확인하세요. 무엇을 하든 성장합니다.");
            } else {
                Text.send(p, "&7다시 오신 것을 환영합니다, &f" + p.getName() + "&7. Lv." + prof.level + " &8(/menu)");
            }
            if (!prof.professionOffers.isEmpty()) Text.send(p, "&e대기 중인 직업 제안 " + prof.professionOffers.size() + "건 &7(/profession)");
            if (prof.setting("auto_quest_board", true)) {
                int n = WB.quests.available(prof, null).size();
                if (n > 0) Text.send(p, "&b수락 가능한 퀘스트 " + n + "개가 있습니다. &7(/quests)");
            }
        }, 40);
    }

    private void onProfileUnload(Player p, PlayerProfile prof) {
        UUIDCleanup.run(p, prof, combatListener, worldTask, menuListener);
    }

    /** Releases every per-player cache on quit. */
    private static final class UUIDCleanup {
        static void run(Player p, PlayerProfile prof, CombatListener combat, WorldTask world, MenuListener menus) {
            WB.stats.strip(p);
            WB.stats.forget(p.getUniqueId());
            WB.skills.forget(p.getUniqueId());
            WB.activity.forget(p.getUniqueId());
            WB.hud.forget(p.getUniqueId());
            SkillEffects.cleanup(p.getUniqueId());
            combat.forget(p.getUniqueId());
            world.forget(p.getUniqueId());
            menus.forget(p.getUniqueId());
        }
    }

    @Override
    public void onDisable() {
        if (WB.db == null) return;
        try {
            if (WB.trade != null) WB.trade.cancelAll();
            if (WB.events != null) WB.events.stopAll();
            TempEntities.removeAll();
            if (WB.npcs != null) WB.npcs.despawnAll();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof local.craftmcp.wildbound.gui.Menu) p.closeInventory();
                if (WB.stats != null) WB.stats.strip(p);
            }
            if (WB.profiles != null) WB.profiles.saveAllBlocking();
            if (WB.guilds != null) WB.guilds.saveAllBlocking();
        } catch (RuntimeException e) {
            getLogger().log(Level.SEVERE, "Error while saving on shutdown", e);
        } finally {
            WB.db.close();
            getLogger().info("Wildbound disabled - all data saved.");
        }
    }
}
