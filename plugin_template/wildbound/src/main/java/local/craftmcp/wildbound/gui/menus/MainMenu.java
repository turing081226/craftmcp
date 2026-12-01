package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.profession.ProfessionService;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** /menu - hub for every Wildbound system. */
public final class MainMenu extends Menu {
    public MainMenu(Player player) {
        super(player, null);
    }

    @Override
    protected String title() { return "&8Wildbound &7- 메인 메뉴"; }

    @Override
    protected void build() {
        fill(Material.BLACK_STAINED_GLASS_PANE);
        set(4, head(), c -> new CharacterMenu(player, this).open());

        set(19, Items.of(Material.PLAYER_HEAD).name("&6캐릭터").lore("&7레벨, 능력치, 직업, 특성, 통계 요약").build(), c -> new CharacterMenu(player, this).open());
        set(20, Items.of(Material.NETHER_STAR).amount(Math.max(1, Math.min(64, prof.attributePoints))).name("&e능력치")
                .lore("&7STR DEX VIT INT PER WIL", prof.attributePoints > 0 ? "&a투자 가능한 포인트: " + prof.attributePoints : "&7투자 가능한 포인트 없음")
                .glow(prof.attributePoints > 0).build(), c -> new AttributeMenu(player, this).open());
        set(21, Items.of(Material.IRON_SWORD).name("&e스킬").lore("&7스킬 트리, 습득, 강화, 단축키 등록", "&7스킬 포인트: &a" + prof.skillPoints)
                .glow(prof.skillPoints > 0).build(), c -> new SkillMenu(player, this).open());
        set(22, Items.of(Material.ENCHANTED_BOOK).name("&d마법").lore("&7주문서, 연구, 숙달, 마나", "&7익힌 주문: &f" + prof.spells.size()).build(),
                c -> new MagicMenu(player, this).open());
        set(23, Items.of(Material.DIAMOND_PICKAXE).name("&6직업").lore("&7발견된 직업과 전문 분야", "&7보유: &f" + professionNames(),
                prof.professionOffers.isEmpty() ? "" : "&a새로운 직업 제안 " + prof.professionOffers.size() + "건!").glow(!prof.professionOffers.isEmpty()).build(),
                c -> new ProfessionMenu(player, this).open());
        set(24, Items.of(Material.TOTEM_OF_UNDYING).name("&d특성").lore("&7행동으로 얻은 특성", "&7획득 " + prof.traits.size() + " / 활성 " + prof.activeTraits.size()).build(),
                c -> new TraitMenu(player, this).open());
        set(25, Items.of(Material.EXPERIENCE_BOTTLE).name("&a숙련도").lore("&710가지 활동 숙련도").build(), c -> new ProficiencyMenu(player, this).open());

        set(28, Items.of(Material.WRITABLE_BOOK).name("&b퀘스트").lore("&7진행 중: &f" + prof.activeQuests.size(), "&7일일·주간·탐험·계약 퀘스트").build(),
                c -> new QuestMenu(player, this).open());
        set(29, Items.of(Material.GOLD_INGOT).name("&e업적").lore("&7달성: &f" + prof.achievements.size() + "/" + WB.achievements.defs().size()).build(),
                c -> new AchievementMenu(player, this).open());
        set(30, Items.of(Material.FILLED_MAP).name("&b탐험 일지").lore("&7발견: &f" + prof.discoveries.size()).build(), c -> new JournalMenu(player, this).open());
        set(31, Items.of(Material.GOLD_BLOCK).name("&6경제").lore("&7소지금: &6" + Text.num(prof.gold) + "G", "&7은행: &6" + Text.num(prof.bank) + "G").build(),
                c -> new EconomyMenu(player, this).open());
        set(32, Items.of(Material.EMERALD).name("&a시장").lore("&7플레이어 고정가 거래소").build(), c -> new MarketMenu(player, this).open());
        set(33, Items.of(Material.BELL).name("&6경매장").lore("&7입찰과 즉시구매").build(), c -> new AuctionMenu(player, this).open());
        set(34, Items.of(Material.CHEST).name("&e우편함").lore("&7판매 대금, 반환 아이템, 보상").build(), c -> new MailboxMenu(player, this).open());

        set(37, Items.of(Material.WHITE_BANNER).name("&3길드").lore(prof.guildId == null ? "&7소속 없음 - 창설 또는 가입" : "&7소속: &f" + guildName()).build(),
                c -> new GuildMenu(player, this).open());
        set(38, Items.of(Material.CAKE).name("&a소셜").lore("&7접속 중인 플레이어, 거래, 초대").build(), c -> new SocialMenu(player, this).open());
        set(39, Items.of(Material.SHIELD).name("&d평판").lore("&7신뢰 " + prof.rep("TRUST") + " / 명예 " + prof.rep("HONOR") + " / 명성 " + prof.rep("FAME")
                + " / 악명 " + prof.rep("NOTORIETY")).build(), c -> new ReputationMenu(player, this).open());
        set(40, Items.of(Material.DIAMOND).name("&b랭킹").lore("&7레벨, 재산, 퀘스트, 업적, 발견, 길드").build(), c -> new LeaderboardMenu(player, this).open());
        set(41, Items.of(Material.BEACON).name("&e월드 이벤트").lore("&7진행 중: &f" + WB.events.active().size() + "개").glow(!WB.events.active().isEmpty()).build(),
                c -> new WorldEventMenu(player, this).open());
        set(42, Items.of(Material.BOOK).name("&7통계").lore("&7활동 기록 전체").build(), c -> new StatsMenu(player, this).open());
        set(43, Items.of(Material.COMPARATOR).name("&7설정").lore("&7HUD, 시전 키, 알림").build(), c -> new SettingsMenu(player, this).open());
    }

    private String guildName() {
        var g = WB.guilds.of(prof);
        return g == null ? "-" : g.name;
    }

    private String professionNames() {
        if (prof.professions.isEmpty()) return "없음";
        StringBuilder sb = new StringBuilder();
        for (String id : prof.professions) {
            ProfessionService.Def d = WB.professions.def(id);
            if (sb.length() > 0) sb.append(", ");
            sb.append(d == null ? id : d.name);
        }
        return sb.toString();
    }

    private ItemStack head() {
        ItemStack it = Items.of(Material.PLAYER_HEAD).name("&6" + player.getName() + " &7Lv." + prof.level)
                .lore("&7경험치 " + Text.bar(WB.leveling.progress(prof), 20, "&e", "&8") + " &f" + Text.pct(WB.leveling.progress(prof)),
                        "&7마나 &b" + (int) prof.mana + "/" + (int) WB.magic.maxMana(prof),
                        "&7Gold &6" + Text.num(prof.gold),
                        "&7직업 &f" + professionNames(),
                        "", "&e클릭: 캐릭터 정보").build();
        if (it.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(player);
            it.setItemMeta(sm);
        }
        return it;
    }
}
