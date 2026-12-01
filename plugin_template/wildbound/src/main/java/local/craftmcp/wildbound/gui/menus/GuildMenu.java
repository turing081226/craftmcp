package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.guild.Guild;
import local.craftmcp.wildbound.guild.GuildService;
import local.craftmcp.wildbound.quest.QuestDef;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Guild hub: create / join when guildless; info, members, bank, storage, project, quests and ranking otherwise. */
public final class GuildMenu extends Menu {
    enum Mode { MAIN, CREATE_TYPE, MEMBERS, RANKING }

    private Mode mode = Mode.MAIN;

    public GuildMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8길드"; }

    @Override
    protected void build() {
        border();
        Guild g = WB.guilds.of(prof);
        switch (mode) {
            case CREATE_TYPE -> createType();
            case MEMBERS -> members(g);
            case RANKING -> ranking();
            default -> {
                if (g == null) noGuild();
                else main(g);
            }
        }
    }

    private void noGuild() {
        set(20, Items.of(Material.WHITE_BANNER).name("&a길드 창설").lore("&7비용: &6" + Text.num(WB.guilds.createCost) + " Gold",
                "&7조건: 레벨 " + WB.guilds.createMinLevel + (WB.guilds.createMinFame > 0 ? ", 명성 " + WB.guilds.createMinFame : ""),
                "&e클릭: 길드 종류 선택").build(), c -> {
            mode = Mode.CREATE_TYPE;
            refresh();
        });
        set(22, Items.of(Material.WRITABLE_BOOK).name("&e초대 수락").lore("&7받은 초대가 있다면 가입합니다.", "&8/guild accept").build(), c -> {
            GuildService.Result r = WB.guilds.acceptInvite(player);
            if (r != GuildService.Result.OK) message("&c가입할 수 없습니다: " + r);
            refresh();
        });
        set(24, Items.of(Material.DIAMOND).name("&b길드 랭킹").build(), c -> {
            mode = Mode.RANKING;
            refresh();
        });
    }

    private void createType() {
        int[] slots = {19, 20, 21, 23, 24, 25};
        int i = 0;
        for (GuildService.TypeDef t : WB.guilds.types().values()) {
            if (i >= slots.length) break;
            List<String> lore = new ArrayList<>();
            for (String l : t.description) lore.add("&7" + l);
            lore.add("");
            lore.add("&6공동 프로젝트:");
            for (GuildService.Project p : t.projects) lore.add("&7 • " + p.name());
            lore.add("");
            lore.add("&e클릭: 이 종류로 창설 (이름 입력)");
            set(slots[i++], Items.of(Items.material(t.icon, Material.WHITE_BANNER)).name("&6" + t.name).lore(lore).hideAll().build(), c ->
                    WB.prompts.ask(player, "&e길드 이름을 입력하세요 (3~16자, 한글/영문/숫자):", s -> {
                        GuildService.Result r = WB.guilds.create(player, s, t.id);
                        switch (r) {
                            case OK -> new GuildMenu(player, parent).open();
                            case NAME_TAKEN -> Text.send(player, "&c이미 사용 중인 이름입니다.");
                            case INVALID_NAME -> Text.send(player, "&c이름 형식이 올바르지 않습니다.");
                            case NO_GOLD -> Text.send(player, "&cGold가 부족합니다.");
                            case REQUIREMENTS -> Text.send(player, "&c창설 조건(레벨/명성)을 충족하지 못했습니다.");
                            case ALREADY_IN_GUILD -> Text.send(player, "&c이미 길드에 소속되어 있습니다.");
                            default -> Text.send(player, "&c창설 실패: " + r);
                        }
                    }));
        }
        set(49, Items.of(Material.ARROW).name("&e돌아가기").build(), c -> {
            mode = Mode.MAIN;
            refresh();
        });
    }

    private void main(Guild g) {
        GuildService.TypeDef type = WB.guilds.types().get(g.type);
        Guild.Member me = g.member(player.getUniqueId());
        set(4, Items.of(type == null ? Material.WHITE_BANNER : Items.material(type.icon, Material.WHITE_BANNER)).name("&6[" + g.tag + "] " + g.name)
                .lore("&7종류: &f" + (type == null ? g.type : type.name), "&7레벨: &eLv." + g.level,
                        "&7" + Text.bar(g.xp / WB.guilds.xpForNext(g.level), 20, "&3", "&8") + " &f" + Text.num(g.xp) + "/" + Text.num(WB.guilds.xpForNext(g.level)),
                        "&7인원: &f" + g.members.size() + "/" + WB.guilds.maxMembers(g),
                        "&7금고: &6" + Text.num(g.bank) + "G",
                        "&7경험치 보너스: &a+" + Text.pct(g.level * WB.guilds.xpBonusPerLevel),
                        "&7완료한 프로젝트: &f" + g.projectsCompleted,
                        "&7내 등급: " + GuildService.rankName(me.rank) + " &7/ 기여도 &f" + Text.num(me.contribution)).hideAll().build(), null);
        GuildService.Project pr = WB.guilds.currentProject(g);
        if (pr != null) set(13, Items.of(Material.BEACON).name("&e공동 프로젝트: " + pr.name())
                .lore("&7" + Text.bar(g.projectProgress / (double) pr.amount(), 20, "&e", "&8") + " &f" + g.projectProgress + "/" + pr.amount(),
                        "&7목표: " + Text.pretty(pr.type().name()) + " " + (pr.target().equals("*") ? "" : Text.pretty(pr.target().replace("#", ""))),
                        "&7보상: 길드 경험치 " + Text.num(pr.reward().guildXp) + ", 금고 " + Text.num(pr.bankGold()) + "G, 길드원 XP " + Text.num(pr.reward().xp),
                        "&8길드원 모두의 활동이 반영됩니다").build(), null);
        set(19, Items.of(Material.PLAYER_HEAD).name("&b길드원 (" + g.members.size() + ")").lore("&e클릭: 목록 / 관리").build(), c -> {
            mode = Mode.MEMBERS;
            page = 0;
            refresh();
        });
        set(20, Items.of(Material.ENDER_CHEST).name("&5길드 창고").lore("&727칸 공용 창고", me.rank == Guild.Rank.RECRUIT ? "&c수습은 넣기만 가능" : "&a넣기/꺼내기 가능").build(), c -> {
            Bukkit.getScheduler().runTask(WB.plugin, () -> player.openInventory(WB.guilds.storage(g)));
        });
        set(21, Items.of(Material.GOLD_BLOCK).name("&6금고 입금").lore("&7금고: " + Text.num(g.bank) + "G", "&7입금액의 10%가 기여도로 반영").build(), c ->
                WB.prompts.ask(player, "&e입금할 금액:", s -> {
                    Long v = ChatPrompt.parseAmount(s);
                    GuildService.Result r = v == null ? GuildService.Result.NO_GOLD : WB.guilds.deposit(player, v);
                    if (r != GuildService.Result.OK) Text.send(player, "&c입금 실패: " + r);
                    new GuildMenu(player, parent).open();
                }));
        set(22, Items.of(Material.GOLD_NUGGET).name("&e금고 출금").lore("&7간부 이상").build(), c ->
                WB.prompts.ask(player, "&e출금할 금액:", s -> {
                    Long v = ChatPrompt.parseAmount(s);
                    GuildService.Result r = v == null ? GuildService.Result.NO_GOLD : WB.guilds.withdraw(player, v);
                    if (r != GuildService.Result.OK) Text.send(player, "&c출금 실패: " + r);
                    new GuildMenu(player, parent).open();
                }));
        List<String> gq = new ArrayList<>();
        for (QuestDef q : WB.quests.defs().values()) if (q.type == QuestDef.Type.GUILD) gq.add("&7 • " + q.name + (prof.activeQuests.containsKey(q.id) ? " &a(진행 중)" : ""));
        if (gq.isEmpty()) gq.add("&7없음");
        gq.add("&e클릭: 퀘스트 메뉴");
        set(23, Items.of(Material.WRITABLE_BOOK).name("&b길드 퀘스트").lore(gq).build(), c -> new QuestMenu(player, this).open());
        set(24, Items.of(Material.DIAMOND).name("&b길드 랭킹").build(), c -> {
            mode = Mode.RANKING;
            refresh();
        });
        set(25, Items.of(Material.PAPER).name("&7길드 채팅").lore("&8/guild c <메시지>").build(), c ->
                WB.prompts.ask(player, "&e길드에 보낼 메시지:", s -> WB.guilds.chat(player, s)));
        set(40, Items.of(Material.IRON_DOOR).name("&c길드 탈퇴").lore(me.rank == Guild.Rank.LEADER ? "&7길드장은 위임 후 탈퇴 (혼자면 해산)" : "&7Shift+우클릭으로 탈퇴").build(), c -> {
            if (!(c.shift() && c.right())) {
                message("&7Shift+우클릭으로 탈퇴합니다.");
                return;
            }
            GuildService.Result r = WB.guilds.leave(player);
            if (r == GuildService.Result.LEADER_MUST_TRANSFER) message("&c다른 길드원에게 길드장을 위임하세요: /guild transfer <이름>");
            refresh();
        });
    }

    private void members(Guild g) {
        if (g == null) {
            mode = Mode.MAIN;
            return;
        }
        boolean leader = player.getUniqueId().equals(g.leader);
        List<Map.Entry<String, Guild.Member>> list = new ArrayList<>(g.members.entrySet());
        list.sort((a, b) -> a.getValue().rank.ordinal() - b.getValue().rank.ordinal());
        paginate(list, CONTENT, e -> {
            Guild.Member m = e.getValue();
            boolean online = Bukkit.getPlayer(UUID.fromString(e.getKey())) != null;
            ItemStack it = Items.of(Material.PLAYER_HEAD).name((online ? "&a" : "&7") + m.name)
                    .lore("&7등급: " + GuildService.rankName(m.rank), "&7기여도: &f" + Text.num(m.contribution), online ? "&a접속 중" : "&8오프라인",
                            leader && m.rank != Guild.Rank.LEADER ? "&e좌클릭: 승급 / 우클릭: 강등 / Shift+우클릭: 추방" : "").build();
            if (online && it.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(Bukkit.getPlayer(UUID.fromString(e.getKey())));
                it.setItemMeta(sm);
            }
            return it;
        }, (e, c) -> {
            Guild.Member m = e.getValue();
            if (!g.can(player.getUniqueId(), Guild.Rank.OFFICER) || m.rank == Guild.Rank.LEADER) return;
            GuildService.Result r;
            if (c.shift() && c.right()) r = WB.guilds.kick(player, m.name);
            else if (c.right()) r = WB.guilds.setRank(player, m.name, m.rank == Guild.Rank.OFFICER ? Guild.Rank.MEMBER : Guild.Rank.RECRUIT);
            else r = WB.guilds.setRank(player, m.name, m.rank == Guild.Rank.RECRUIT ? Guild.Rank.MEMBER : Guild.Rank.OFFICER);
            if (r != GuildService.Result.OK) message("&c처리할 수 없습니다: " + r);
            refresh();
        });
        set(49, Items.of(Material.ARROW).name("&e돌아가기").build(), c -> {
            mode = Mode.MAIN;
            refresh();
        });
    }

    private void ranking() {
        List<Guild> list = WB.guilds.ranking();
        int i = 0;
        for (Guild g : list) {
            if (i >= CONTENT.length) break;
            GuildService.TypeDef t = WB.guilds.types().get(g.type);
            set(CONTENT[i], Items.of(t == null ? Material.WHITE_BANNER : Items.material(t.icon, Material.WHITE_BANNER), Math.min(64, i + 1))
                    .name("&e#" + (i + 1) + " &6[" + g.tag + "] " + g.name).lore("&7Lv." + g.level + " (" + Text.num(g.xp) + " xp)",
                            "&7인원 " + g.members.size() + ", 프로젝트 " + g.projectsCompleted, "&7종류: " + (t == null ? g.type : t.name)).hideAll().build(), null);
            i++;
        }
        if (list.isEmpty()) set(22, Items.of(Material.BARRIER).name("&7아직 길드가 없습니다.").build(), null);
        set(49, Items.of(Material.ARROW).name("&e돌아가기").build(), c -> {
            mode = Mode.MAIN;
            refresh();
        });
    }
}
