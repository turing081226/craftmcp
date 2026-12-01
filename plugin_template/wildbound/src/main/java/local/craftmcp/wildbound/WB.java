package local.craftmcp.wildbound;

import local.craftmcp.wildbound.achievement.AchievementService;
import local.craftmcp.wildbound.attribute.AttributeService;
import local.craftmcp.wildbound.attribute.StatService;
import local.craftmcp.wildbound.config.ConfigManager;
import local.craftmcp.wildbound.core.CustomItems;
import local.craftmcp.wildbound.discovery.DiscoveryService;
import local.craftmcp.wildbound.economy.AuctionService;
import local.craftmcp.wildbound.economy.EconomyService;
import local.craftmcp.wildbound.economy.MailboxService;
import local.craftmcp.wildbound.economy.MarketService;
import local.craftmcp.wildbound.economy.TradeService;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.guild.GuildService;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.npc.NpcService;
import local.craftmcp.wildbound.player.HudService;
import local.craftmcp.wildbound.player.ProfileService;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.Leveling;
import local.craftmcp.wildbound.progression.ProgressionService;
import local.craftmcp.wildbound.progression.RewardService;
import local.craftmcp.wildbound.quest.QuestService;
import local.craftmcp.wildbound.reputation.ReputationService;
import local.craftmcp.wildbound.skill.SkillService;
import local.craftmcp.wildbound.stats.LeaderboardService;
import local.craftmcp.wildbound.storage.Database;
import local.craftmcp.wildbound.trait.TraitService;
import local.craftmcp.wildbound.worldevent.WorldEventService;

/** Composition root: every service instance, wired once in {@link WildboundPlugin#onEnable()}. */
public final class WB {
    public static WildboundPlugin plugin;
    public static ConfigManager config;
    public static Database db;
    public static ProfileService profiles;
    public static Leveling leveling;
    public static StatService stats;
    public static AttributeService attributes;
    public static ProgressionService progression;
    public static ActivityService activity;
    public static RewardService rewards;
    public static ProfessionService professions;
    public static TraitService traits;
    public static SkillService skills;
    public static MagicService magic;
    public static QuestService quests;
    public static AchievementService achievements;
    public static DiscoveryService discoveries;
    public static ReputationService reputation;
    public static EconomyService economy;
    public static MailboxService mailbox;
    public static MarketService market;
    public static AuctionService auction;
    public static TradeService trade;
    public static NpcService npcs;
    public static GuildService guilds;
    public static WorldEventService events;
    public static LeaderboardService leaderboard;
    public static HudService hud;
    public static ChatPrompt prompts;
    public static CustomItems items;

    private WB() {}
}
