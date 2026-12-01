package local.craftmcp.wildbound.command;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.AttributeAllocator;
import local.craftmcp.wildbound.common.ProficiencyKeys;
import local.craftmcp.wildbound.common.StatNames;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.AuctionService;
import local.craftmcp.wildbound.economy.MarketService;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.gui.menus.AchievementMenu;
import local.craftmcp.wildbound.gui.menus.AttributeMenu;
import local.craftmcp.wildbound.gui.menus.AuctionMenu;
import local.craftmcp.wildbound.gui.menus.CharacterMenu;
import local.craftmcp.wildbound.gui.menus.EconomyMenu;
import local.craftmcp.wildbound.gui.menus.GuildMenu;
import local.craftmcp.wildbound.gui.menus.JournalMenu;
import local.craftmcp.wildbound.gui.menus.LeaderboardMenu;
import local.craftmcp.wildbound.gui.menus.MagicMenu;
import local.craftmcp.wildbound.gui.menus.MailboxMenu;
import local.craftmcp.wildbound.gui.menus.MainMenu;
import local.craftmcp.wildbound.gui.menus.MarketMenu;
import local.craftmcp.wildbound.gui.menus.ProfessionMenu;
import local.craftmcp.wildbound.gui.menus.QuestMenu;
import local.craftmcp.wildbound.gui.menus.ReputationMenu;
import local.craftmcp.wildbound.gui.menus.SettingsMenu;
import local.craftmcp.wildbound.gui.menus.SkillMenu;
import local.craftmcp.wildbound.gui.menus.TraitMenu;
import local.craftmcp.wildbound.guild.Guild;
import local.craftmcp.wildbound.guild.GuildService;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.quest.QuestDef;
import local.craftmcp.wildbound.quest.QuestLogic;
import local.craftmcp.wildbound.quest.QuestService;
import local.craftmcp.wildbound.skill.SkillService;
import local.craftmcp.wildbound.stats.LeaderboardService;
import local.craftmcp.wildbound.trait.TraitService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Player commands. Every mutation goes through the same service methods the GUI uses. */
public final class Commands implements TabExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) {
            Text.send(sender, "&c플레이어만 사용할 수 있습니다. (관리자 명령어: /rpg)");
            return true;
        }
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) {
            Text.send(p, "&c프로필을 불러오는 중입니다. 잠시 후 다시 시도하세요.");
            return true;
        }
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        try {
            switch (name) {
                case "menu" -> new MainMenu(p).open();
                case "profile" -> profile(p, prof, a);
                case "stats" -> stats(p, prof, a);
                case "skills" -> skills(p, prof, a);
                case "cast" -> cast(p, a);
                case "spells" -> spells(p, prof, a);
                case "profession" -> profession(p, prof, a);
                case "traits" -> traits(p, prof, a);
                case "quests" -> new QuestMenu(p, null).open();
                case "quest" -> quest(p, prof, a);
                case "journal" -> new JournalMenu(p, null).open();
                case "achievements" -> new AchievementMenu(p, null).open();
                case "reputation" -> new ReputationMenu(p, null).open();
                case "balance" -> balance(p, prof, a);
                case "pay" -> pay(p, prof, a);
                case "mail" -> new MailboxMenu(p, null).open();
                case "market" -> market(p, a);
                case "auction" -> auction(p, a);
                case "trade" -> trade(p, a);
                case "guild" -> guild(p, prof, a);
                case "leaderboard" -> leaderboard(p, a);
                case "settings" -> new SettingsMenu(p, null).open();
                default -> {
                    return false;
                }
            }
        } catch (RuntimeException ex) {
            Text.send(p, "&c명령 처리 중 오류가 발생했습니다.");
            WB.plugin.getLogger().warning("command /" + name + " failed: " + ex);
            ex.printStackTrace();
        }
        return true;
    }

    private static Long num(Player p, String s) {
        Long v = ChatPrompt.parseAmount(s);
        if (v == null) Text.send(p, "&c올바른 숫자가 아닙니다: " + s);
        return v;
    }

    // ---- character -------------------------------------------------------------------------------

    private void profile(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0) {
            new CharacterMenu(p, null).open();
            return;
        }
        Player t = Bukkit.getPlayerExact(a[0]);
        PlayerProfile tp = t == null ? null : WB.profiles.get(t);
        if (tp == null) {
            Text.send(p, "&c접속 중인 플레이어가 아닙니다.");
            return;
        }
        Text.raw(p, "&8&m-------&r &6" + tp.name + " &7Lv." + tp.level + " &8&m-------");
        Text.raw(p, "&7직업: &f" + (tp.professions.isEmpty() ? "없음" : tp.professions.stream().map(id -> {
            ProfessionService.Def d = WB.professions.def(id);
            return d == null ? id : d.name + " [" + WB.professions.rankName(WB.professions.rank(tp, id)) + "]";
        }).collect(Collectors.joining(", "))));
        Text.raw(p, "&7특성: &f" + (tp.activeTraits.isEmpty() ? "없음" : tp.activeTraits.stream().map(Text::pretty).collect(Collectors.joining(", "))));
        StringBuilder attrs = new StringBuilder();
        for (String k : ProficiencyKeys.ATTRIBUTES) attrs.append("&7").append(k).append(" &f").append(tp.attr(k)).append("  ");
        Text.raw(p, attrs.toString());
        Guild g = WB.guilds.of(tp);
        Text.raw(p, "&7길드: &f" + (g == null ? "없음" : g.name) + " &8| &7업적 &f" + tp.achievements.size() + " &8| &7발견 &f" + tp.discoveries.size()
                + " &8| &7퀘스트 &f" + tp.stat("quests_completed"));
        Text.raw(p, "&7평판: 신뢰 " + tp.rep("TRUST") + " / 명예 " + tp.rep("HONOR") + " / 명성 " + tp.rep("FAME") + " / 악명 " + tp.rep("NOTORIETY"));
    }

    private void stats(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0) {
            new AttributeMenu(p, null).open();
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "add" -> {
                if (a.length < 2) {
                    Text.send(p, "&e사용법: /stats add <STR|DEX|VIT|INT|PER|WIL> [포인트]");
                    return;
                }
                int n = 1;
                if (a.length >= 3) {
                    Long v = num(p, a[2]);
                    if (v == null) return;
                    n = (int) Math.min(100, v);
                }
                AttributeAllocator.Result r = WB.attributes.allocate(p, prof, a[1].toUpperCase(Locale.ROOT), n);
                if (r == AttributeAllocator.Result.OK) Text.send(p, "&a" + a[1].toUpperCase(Locale.ROOT) + " +" + n + " &7(현재 " + prof.attr(a[1].toUpperCase(Locale.ROOT))
                        + ", 남은 포인트 " + prof.attributePoints + ")");
            }
            case "reset" -> WB.attributes.reset(p, prof, false);
            case "list", "info" -> {
                Text.raw(p, "&8&m------&r &6통계 &8&m------");
                for (String k : StatNames.NAMES.keySet()) if (prof.stat(k) != 0) Text.raw(p, "&7" + StatNames.name(k) + ": &f" + Text.num(prof.stat(k)));
            }
            default -> Text.send(p, "&e사용법: /stats [add <능력치> [n] | reset | list]");
        }
    }

    private void skills(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0) {
            new SkillMenu(p, null).open();
            return;
        }
        if (a.length < 2) {
            Text.send(p, "&e사용법: /skills <learn|use|bind|unbind|info> <스킬> | /skills slot <1-" + SkillService.HOTBAR_SIZE + ">");
            return;
        }
        if (a[0].equalsIgnoreCase("slot")) {
            Long n = num(p, a[1]);
            if (n == null) return;
            if (n < 1 || n > prof.hotbar.size()) {
                Text.send(p, "&c1 ~ " + prof.hotbar.size() + " 사이의 슬롯을 지정하세요.");
                return;
            }
            prof.selectedSlot = (int) (n - 1);
            Text.send(p, "&a선택한 능력: " + WB.skills.label(prof.hotbar.get(prof.selectedSlot)));
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        SkillService.Def d = WB.skills.def(id);
        if (d == null) {
            Text.send(p, "&c알 수 없는 스킬: " + id);
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "learn", "upgrade" -> {
                SkillService.LearnResult r = WB.skills.spendPoint(prof, p, id);
                if (r != SkillService.LearnResult.OK) Text.send(p, "&c실패: " + r);
            }
            case "use" -> WB.skills.use(p, id);
            case "bind" -> Text.send(p, prof.skillRank(id) > 0 && WB.skills.bind(prof, "skill:" + id) ? "&a단축 슬롯에 등록했습니다." : "&c등록할 수 없습니다.");
            case "unbind" -> {
                WB.skills.unbind(prof, "skill:" + id);
                Text.send(p, "&7단축 슬롯에서 해제했습니다.");
            }
            case "info" -> {
                Text.raw(p, "&e" + d.name + " &7(" + d.koreanName + ", " + SkillService.typeName(d.type) + ") 랭크 " + prof.skillRank(id) + "/" + d.maxRank);
                for (String l : d.description) Text.raw(p, "&7" + l);
            }
            default -> Text.send(p, "&e사용법: /skills <learn|use|bind|unbind|info> <스킬>");
        }
    }

    private void cast(Player p, String[] a) {
        if (a.length == 0) {
            WB.skills.castSelected(p);
            return;
        }
        String id = a[0].toLowerCase(Locale.ROOT);
        if (WB.magic.def(id) != null) WB.magic.cast(p, id);
        else if (WB.skills.def(id) != null) WB.skills.use(p, id);
        else Text.send(p, "&c알 수 없는 주문/스킬: " + id);
    }

    private void spells(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0) {
            new MagicMenu(p, null).open();
            return;
        }
        if (a[0].equalsIgnoreCase("research") && a.length >= 2) {
            MagicService.ResearchResult r = WB.magic.research(p, prof, a[1].toLowerCase(Locale.ROOT));
            if (r != MagicService.ResearchResult.OK) Text.send(p, "&c연구 실패: " + r);
        } else if (a[0].equalsIgnoreCase("bind") && a.length >= 2) {
            String id = a[1].toLowerCase(Locale.ROOT);
            Text.send(p, prof.spells.contains(id) && WB.skills.bind(prof, "spell:" + id) ? "&a단축 슬롯에 등록했습니다." : "&c등록할 수 없습니다.");
        } else if (a[0].equalsIgnoreCase("list")) {
            for (MagicService.SpellDef d : WB.magic.defs().values())
                Text.raw(p, (prof.spells.contains(d.id) ? "&a✔ " : "&8✘ ") + "&d" + d.name + " &7(" + d.id + ", " + Text.pretty(d.school) + ", 마나 " + (int) d.mana + ")");
        } else Text.send(p, "&e사용법: /spells [research <주문> | bind <주문> | list]");
    }

    private void profession(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0) {
            new ProfessionMenu(p, null).open();
            return;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            for (ProfessionService.Def d : WB.professions.defs().values()) {
                String st = prof.hasProfession(d.id) ? "&a[보유]" : prof.professionOffers.containsKey(d.id) ? "&e[제안]" : "&8[미발견]";
                Text.raw(p, st + " &f" + d.name + " &7(" + d.id + ", " + Text.pretty(d.category) + ")");
            }
            return;
        }
        if (a.length < 2) {
            Text.send(p, "&e사용법: /profession <accept|decline|leave|primary|list> <직업>");
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "accept" -> {
                ProfessionService.Result r = WB.professions.accept(prof, p, id, false);
                switch (r) {
                    case OK -> { }
                    case FULL -> Text.send(p, "&c직업 슬롯이 가득 찼습니다. /profession leave <직업>");
                    case NOT_OFFERED -> Text.send(p, "&c아직 제안받지 않은 직업입니다.");
                    case REQUIREMENTS -> Text.send(p, "&c이 직업의 자질이 아직 드러나지 않았습니다.");
                    case ALREADY -> Text.send(p, "&7이미 보유한 직업입니다.");
                    default -> Text.send(p, "&c알 수 없는 직업입니다.");
                }
            }
            case "decline" -> {
                if (!WB.professions.decline(prof, p, id)) Text.send(p, "&c해당 직업 제안이 없습니다.");
            }
            case "leave" -> {
                if (!WB.professions.leave(prof, p, id)) Text.send(p, "&c보유하지 않은 직업입니다.");
            }
            case "primary" -> Text.send(p, WB.professions.setPrimary(prof, id) ? "&a주 직업을 변경했습니다." : "&c보유하지 않은 직업입니다.");
            default -> Text.send(p, "&e사용법: /profession <accept|decline|leave|primary|list> <직업>");
        }
    }

    private void traits(Player p, PlayerProfile prof, String[] a) {
        if (a.length < 2 || !a[0].equalsIgnoreCase("toggle")) {
            new TraitMenu(p, null).open();
            return;
        }
        TraitService.Def d = WB.traits.def(a[1]);
        if (d == null) {
            Text.send(p, "&c알 수 없는 특성입니다.");
            return;
        }
        TraitService.Result r = WB.traits.toggle(prof, d.id, !prof.activeTraits.contains(d.id));
        Text.send(p, r == TraitService.Result.OK ? "&a" + d.name + ": " + (prof.activeTraits.contains(d.id) ? "활성" : "비활성") : "&c실패: " + r);
    }

    private void quest(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0 || a[0].equalsIgnoreCase("list")) {
            WB.quests.refreshBoards(prof);
            Text.raw(p, "&8&m------&r &b진행 중인 퀘스트 &8&m------");
            for (PlayerProfile.QuestProgress qp : prof.activeQuests.values()) {
                QuestDef q = WB.quests.def(qp.id);
                if (q != null) Text.raw(p, "&b" + q.name + " &7(" + q.id + ") " + Text.pct(QuestLogic.progress(q, qp)));
            }
            Text.raw(p, "&8&m------&r &e수락 가능 &8&m------");
            for (QuestDef q : WB.quests.available(prof, null)) Text.raw(p, "&e" + q.name + " &7(" + q.id + ", " + QuestDef.typeName(q.type) + ")");
            Text.raw(p, "&8/quest accept <id> · /quest abandon <id> · /quest info <id>");
            return;
        }
        if (a.length < 2) {
            Text.send(p, "&e사용법: /quest <list|accept|abandon|info> <id>");
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "accept" -> {
                QuestService.AcceptResult r = WB.quests.accept(prof, p, id, null);
                switch (r) {
                    case OK -> { }
                    case WRONG_NPC -> {
                        QuestDef q = WB.quests.def(id);
                        Text.send(p, "&c이 퀘스트는 " + WB.npcs.displayName(q.giver) + "에게서 받을 수 있습니다.");
                    }
                    default -> Text.send(p, "&c수락할 수 없습니다: " + r);
                }
            }
            case "abandon" -> {
                if (!WB.quests.abandon(prof, p, id)) Text.send(p, "&c진행 중이 아닌 퀘스트입니다.");
            }
            case "info" -> {
                QuestDef q = WB.quests.def(id);
                if (q == null) {
                    Text.send(p, "&c알 수 없는 퀘스트입니다.");
                    return;
                }
                Text.raw(p, "&b" + q.name + " &7(" + QuestDef.typeName(q.type) + ")");
                for (String l : q.description) Text.raw(p, "&7" + l);
                for (QuestDef.Objective o : q.objectives) Text.raw(p, "&7▸ " + o.description);
                for (String r : q.reward.describe()) Text.raw(p, "  " + r);
            }
            default -> Text.send(p, "&e사용법: /quest <list|accept|abandon|info> <id>");
        }
    }

    // ---- economy -----------------------------------------------------------------------------------

    private void balance(Player p, PlayerProfile prof, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("pay")) {
            pay(p, prof, Arrays.copyOfRange(a, 1, a.length));
            return;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("menu")) {
            new EconomyMenu(p, null).open();
            return;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("history")) {
            WB.economy.history(p.getUniqueId(), 10).thenAccept(list -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
                Text.raw(p, "&8&m------&r &6최근 거래 &8&m------");
                for (var t : list) Text.raw(p, (t.amount() >= 0 ? "&a+" : "&c") + Text.num(t.amount()) + " &7" + t.reason() + " &8→ " + Text.num(t.balanceAfter()));
            }));
            return;
        }
        Text.send(p, "&6소지금: &e" + Text.num(prof.gold) + " Gold &7| 은행: &e" + Text.num(prof.bank) + " Gold &8(/balance menu|history|pay)");
    }

    private void pay(Player p, PlayerProfile prof, String[] a) {
        if (a.length < 2) {
            Text.send(p, "&e사용법: /pay <플레이어> <금액>");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[0]);
        PlayerProfile tp = t == null ? null : WB.profiles.get(t);
        if (tp == null || t.equals(p)) {
            Text.send(p, "&c송금할 수 없는 대상입니다.");
            return;
        }
        Long v = num(p, a[1]);
        if (v == null) return;
        if (v <= 0 || !WB.economy.transfer(prof, tp, v, "pay")) {
            Text.send(p, "&c송금 실패 (잔액 부족 또는 잘못된 금액)");
            return;
        }
        WB.profiles.save(prof);
        WB.profiles.save(tp);
        Text.send(p, "&a" + t.getName() + "님에게 " + Text.num(v) + "G를 보냈습니다.");
        Text.send(t, "&a" + p.getName() + "님이 " + Text.num(v) + "G를 보냈습니다.");
    }

    private void market(Player p, String[] a) {
        if (a.length == 0) {
            new MarketMenu(p, null).open();
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "sell" -> {
                if (a.length < 2) {
                    Text.send(p, "&e사용법: /market sell <가격> (손에 든 아이템)");
                    return;
                }
                Long v = num(p, a[1]);
                if (v != null) marketResult(p, WB.market.create(p, v));
            }
            case "buy" -> {
                Long id = a.length >= 2 ? num(p, a[1]) : null;
                if (id != null) marketResult(p, WB.market.buy(p, id));
            }
            case "cancel" -> {
                Long id = a.length >= 2 ? num(p, a[1]) : null;
                if (id != null) {
                    MarketService.Result r = WB.market.cancel(p, id, false);
                    if (r == MarketService.Result.OK) Text.send(p, "&a등록을 취소했습니다.");
                    else marketResult(p, r);
                }
            }
            case "search" -> new MarketMenu(p, null).search(a.length >= 2 ? String.join(" ", Arrays.copyOfRange(a, 1, a.length)) : null).open();
            case "list" -> {
                for (MarketService.Listing l : WB.market.browse(a.length >= 2 ? a[1] : null, null))
                    Text.raw(p, "&8#" + l.id + " &f" + Text.strip(local.craftmcp.wildbound.core.Items.describe(l.item)) + " &6" + Text.num(l.price) + "G &7(" + l.sellerName + ")");
            }
            default -> Text.send(p, "&e사용법: /market [sell <가격> | buy <id> | cancel <id> | search <검색어> | list]");
        }
    }

    private static void marketResult(Player p, MarketService.Result r) {
        if (r == MarketService.Result.OK) return;
        Text.send(p, "&c시장 처리 실패: " + switch (r) {
            case INVALID_PRICE -> "가격 범위 오류";
            case NO_ITEM -> "손에 아이템 없음";
            case LIMIT -> "등록 한도 초과";
            case NO_FEE -> "수수료 부족";
            case NOT_FOUND -> "상품 없음";
            case OWN -> "자신의 상품";
            case NO_GOLD -> "Gold 부족";
            case NO_SPACE -> "가방 공간 부족";
            case NOT_OWNER -> "본인 상품 아님";
            default -> r.name();
        });
    }

    private void auction(Player p, String[] a) {
        if (a.length == 0) {
            new AuctionMenu(p, null).open();
            return;
        }
        AuctionService.Result r;
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "sell" -> {
                if (a.length < 2) {
                    Text.send(p, "&e사용법: /auction sell <시작가> [즉시구매가]");
                    return;
                }
                Long start = num(p, a[1]);
                Long buy = a.length >= 3 ? num(p, a[2]) : Long.valueOf(0);
                if (start == null || buy == null) return;
                r = WB.auction.create(p, start, buy);
            }
            case "bid" -> {
                if (a.length < 3) {
                    Text.send(p, "&e사용법: /auction bid <id> <금액>");
                    return;
                }
                Long id = num(p, a[1]), amt = num(p, a[2]);
                if (id == null || amt == null) return;
                r = WB.auction.bid(p, id, amt);
            }
            case "buyout" -> {
                Long id = a.length >= 2 ? num(p, a[1]) : null;
                if (id == null) return;
                r = WB.auction.buyout(p, id);
            }
            case "cancel" -> {
                Long id = a.length >= 2 ? num(p, a[1]) : null;
                if (id == null) return;
                r = WB.auction.cancel(p, id, false);
                if (r == AuctionService.Result.OK) Text.send(p, "&a경매를 취소했습니다. 아이템은 우편함으로 반환됩니다.");
            }
            case "list" -> {
                for (AuctionService.Auction au : WB.auction.list())
                    Text.raw(p, "&8#" + au.id + " &f" + Text.strip(local.craftmcp.wildbound.core.Items.describe(au.item)) + " &6" + Text.num(au.bidder == null ? au.startBid : au.currentBid)
                            + "G" + (au.buyout > 0 ? " &7(즉구 " + Text.num(au.buyout) + ")" : ""));
                return;
            }
            default -> {
                Text.send(p, "&e사용법: /auction [sell <시작가> [즉구가] | bid <id> <금액> | buyout <id> | cancel <id> | list]");
                return;
            }
        }
        if (r != AuctionService.Result.OK) Text.send(p, "&c경매 처리 실패: " + r);
    }

    private void trade(Player p, String[] a) {
        if (a.length == 0) {
            Text.send(p, "&e사용법: /trade <플레이어> | accept [플레이어] | deny");
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "accept" -> WB.trade.accept(p, a.length >= 2 ? a[1] : null);
            case "deny" -> WB.trade.deny(p);
            default -> {
                Player t = Bukkit.getPlayerExact(a[0]);
                if (t == null) Text.send(p, "&c접속 중인 플레이어가 아닙니다.");
                else WB.trade.request(p, t);
            }
        }
    }

    private void guild(Player p, PlayerProfile prof, String[] a) {
        if (a.length == 0) {
            new GuildMenu(p, null).open();
            return;
        }
        GuildService.Result r = null;
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (a.length < 3) {
                    Text.send(p, "&e사용법: /guild create <종류> <이름> &7(종류: " + String.join(", ", WB.guilds.types().keySet()) + ")");
                    return;
                }
                r = WB.guilds.create(p, String.join(" ", Arrays.copyOfRange(a, 2, a.length)), a[1]);
            }
            case "invite" -> {
                Player t = a.length >= 2 ? Bukkit.getPlayerExact(a[1]) : null;
                if (t == null) {
                    Text.send(p, "&c접속 중인 플레이어를 지정하세요.");
                    return;
                }
                r = WB.guilds.invite(p, t);
                if (r == GuildService.Result.OK) Text.send(p, "&a" + t.getName() + "님을 초대했습니다.");
            }
            case "accept" -> r = WB.guilds.acceptInvite(p);
            case "deny" -> {
                WB.guilds.denyInvite(p);
                Text.send(p, "&7초대를 거절했습니다.");
                return;
            }
            case "leave" -> r = WB.guilds.leave(p);
            case "kick" -> r = a.length >= 2 ? WB.guilds.kick(p, a[1]) : GuildService.Result.NOT_FOUND;
            case "promote" -> r = a.length >= 2 ? WB.guilds.setRank(p, a[1], Guild.Rank.OFFICER) : GuildService.Result.NOT_FOUND;
            case "member" -> r = a.length >= 2 ? WB.guilds.setRank(p, a[1], Guild.Rank.MEMBER) : GuildService.Result.NOT_FOUND;
            case "demote" -> r = a.length >= 2 ? WB.guilds.setRank(p, a[1], Guild.Rank.RECRUIT) : GuildService.Result.NOT_FOUND;
            case "transfer" -> r = a.length >= 2 ? WB.guilds.setRank(p, a[1], Guild.Rank.LEADER) : GuildService.Result.NOT_FOUND;
            case "deposit" -> {
                Long v = a.length >= 2 ? num(p, a[1]) : null;
                if (v == null) return;
                r = WB.guilds.deposit(p, v);
            }
            case "withdraw" -> {
                Long v = a.length >= 2 ? num(p, a[1]) : null;
                if (v == null) return;
                r = WB.guilds.withdraw(p, v);
            }
            case "storage" -> {
                Guild g = WB.guilds.of(prof);
                if (g == null) r = GuildService.Result.NOT_IN_GUILD;
                else p.openInventory(WB.guilds.storage(g));
            }
            case "c", "chat" -> WB.guilds.chat(p, String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
            case "disband" -> {
                Guild g = WB.guilds.of(prof);
                r = g == null ? GuildService.Result.NOT_IN_GUILD : WB.guilds.disband(g, p);
            }
            case "info" -> {
                Guild g = WB.guilds.of(prof);
                if (g == null) {
                    Text.send(p, "&7길드에 소속되어 있지 않습니다.");
                    return;
                }
                Text.raw(p, "&6[" + g.tag + "] " + g.name + " &7Lv." + g.level + " · " + g.members.size() + "명 · 금고 " + Text.num(g.bank) + "G");
                GuildService.Project pr = WB.guilds.currentProject(g);
                if (pr != null) Text.raw(p, "&7프로젝트: &e" + pr.name() + " &f" + g.projectProgress + "/" + pr.amount());
                g.members.values().forEach(m -> Text.raw(p, "  " + GuildService.rankName(m.rank) + " &f" + m.name + " &8(기여 " + Text.num(m.contribution) + ")"));
            }
            case "list" -> {
                int i = 1;
                for (Guild g : WB.guilds.ranking()) Text.raw(p, "&e#" + i++ + " &6[" + g.tag + "] " + g.name + " &7Lv." + g.level + " (" + g.members.size() + "명)");
            }
            default -> Text.send(p, "&e사용법: /guild [create|invite|accept|deny|leave|kick|promote|member|demote|transfer|deposit|withdraw|storage|c|info|list|disband]");
        }
        if (r != null && r != GuildService.Result.OK) Text.send(p, "&c길드 처리 실패: " + r);
    }

    private void leaderboard(Player p, String[] a) {
        if (a.length == 0) {
            new LeaderboardMenu(p, null).open();
            return;
        }
        LeaderboardService.Category cat;
        try {
            cat = LeaderboardService.Category.valueOf(a[0].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Text.send(p, "&e카테고리: level, gold, quests, achievements, discoveries, playtime");
            return;
        }
        int i = 1;
        Text.raw(p, "&8&m------&r &b" + LeaderboardService.label(cat) + " 랭킹 &8&m------");
        for (LeaderboardService.Entry e : WB.leaderboard.top(cat, 10)) Text.raw(p, "&e#" + i++ + " &f" + e.name() + " &7" + Text.num(e.value()));
    }

    // ---- tab completion -----------------------------------------------------------------------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] a) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        List<String> opts = new ArrayList<>();
        if (a.length == 1) {
            switch (name) {
                case "stats" -> opts.addAll(List.of("add", "reset", "list"));
                case "skills" -> opts.addAll(List.of("learn", "use", "bind", "unbind", "info", "slot"));
                case "cast" -> {
                    opts.addAll(WB.magic.defs().keySet());
                    opts.addAll(WB.skills.defs().keySet());
                }
                case "spells" -> opts.addAll(List.of("research", "bind", "list"));
                case "profession" -> opts.addAll(List.of("accept", "decline", "leave", "primary", "list"));
                case "traits" -> opts.add("toggle");
                case "quest" -> opts.addAll(List.of("list", "accept", "abandon", "info"));
                case "balance" -> opts.addAll(List.of("menu", "history", "pay"));
                case "market" -> opts.addAll(List.of("sell", "buy", "cancel", "search", "list"));
                case "auction" -> opts.addAll(List.of("sell", "bid", "buyout", "cancel", "list"));
                case "trade" -> {
                    opts.addAll(List.of("accept", "deny"));
                    Bukkit.getOnlinePlayers().forEach(pl -> opts.add(pl.getName()));
                }
                case "guild" -> opts.addAll(List.of("create", "invite", "accept", "deny", "leave", "kick", "promote", "member", "demote", "transfer",
                        "deposit", "withdraw", "storage", "c", "info", "list", "disband"));
                case "leaderboard" -> Arrays.stream(LeaderboardService.Category.values()).forEach(c -> opts.add(c.name().toLowerCase(Locale.ROOT)));
                case "pay", "profile" -> Bukkit.getOnlinePlayers().forEach(pl -> opts.add(pl.getName()));
                default -> { }
            }
        } else if (a.length == 2) {
            switch (name) {
                case "stats" -> {
                    if (a[0].equalsIgnoreCase("add")) opts.addAll(ProficiencyKeys.ATTRIBUTES);
                }
                case "skills" -> opts.addAll(WB.skills.defs().keySet());
                case "spells" -> opts.addAll(WB.magic.defs().keySet());
                case "profession" -> opts.addAll(WB.professions.defs().keySet());
                case "traits" -> opts.addAll(WB.traits.defs().keySet());
                case "quest" -> opts.addAll(WB.quests.defs().keySet());
                case "guild" -> {
                    if (a[0].equalsIgnoreCase("create")) opts.addAll(WB.guilds.types().keySet());
                    else Bukkit.getOnlinePlayers().forEach(pl -> opts.add(pl.getName()));
                }
                case "balance" -> Bukkit.getOnlinePlayers().forEach(pl -> opts.add(pl.getName()));
                default -> { }
            }
        }
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        return opts.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).sorted().collect(Collectors.toList());
    }
}
