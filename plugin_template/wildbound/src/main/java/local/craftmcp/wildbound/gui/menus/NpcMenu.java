package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.npc.NpcDef;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.RewardService;
import local.craftmcp.wildbound.quest.QuestDef;
import local.craftmcp.wildbound.quest.QuestLogic;
import local.craftmcp.wildbound.quest.QuestService;
import local.craftmcp.wildbound.reputation.ReputationService;
import local.craftmcp.wildbound.skill.SkillService;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** NPC interaction GUI: talk, shop (buy / sell), quests (accept / turn in), services and teaching. */
public final class NpcMenu extends Menu {
    enum Mode { MAIN, BUY, SELL, QUESTS, TEACH }

    private final NpcDef npc;
    private Mode mode = Mode.MAIN;

    public NpcMenu(Player player, Menu parent, NpcDef npc) {
        super(player, parent);
        this.npc = npc;
    }

    @Override
    protected String title() { return Text.strip(npc.name) + (npc.title.isEmpty() ? "" : " - " + npc.title); }

    @Override
    protected void build() {
        border();
        ReputationService.Tier tier = WB.reputation.tier(prof, npc.id);
        set(4, Items.of(Material.VILLAGER_SPAWN_EGG).name(npc.name).lore("&7" + npc.title, "&7관계: " + ReputationService.tierName(tier),
                "&7구매가 x" + Text.num(WB.reputation.buyMultiplier(prof, npc.id)) + " / 판매가 x" + Text.num(WB.reputation.sellMultiplier(prof, npc.id)),
                "&7소지금: &6" + Text.num(prof.gold) + "G").build(), null);
        switch (mode) {
            case BUY -> buy();
            case SELL -> sell();
            case QUESTS -> quests();
            case TEACH -> teach();
            default -> main();
        }
        if (mode != Mode.MAIN) set(49, Items.of(Material.ARROW).name("&e돌아가기").build(), c -> {
            mode = Mode.MAIN;
            page = 0;
            refresh();
        });
    }

    private void main() {
        set(19, Items.of(Material.WRITABLE_BOOK).name("&f대화").lore("&7이야기를 나눕니다.", "&8소문과 힌트를 들을 수 있습니다.").build(), c -> {
            Text.raw(player, Text.c(npc.name) + " &7» &f" + WB.npcs.greeting(prof, npc));
            Text.raw(player, Text.c(npc.name) + " &7» &7" + WB.npcs.rumor(npc));
        });
        if (!npc.sells.isEmpty()) set(20, Items.of(Material.EMERALD).name("&a구매").lore("&7상품 " + npc.sells.size() + "종").build(), c -> {
            mode = Mode.BUY;
            page = 0;
            refresh();
        });
        if (!npc.buys.isEmpty()) set(21, Items.of(Material.GOLD_INGOT).name("&6판매").lore("&7매입 품목 " + npc.buys.size() + "종",
                "&7오늘 남은 자금: &6" + Text.num(WB.npcs.treasuryLeft(npc)) + "G").build(), c -> {
            mode = Mode.SELL;
            page = 0;
            refresh();
        });
        List<QuestDef> avail = WB.quests.available(prof, npc.id);
        int turnIns = 0;
        for (PlayerProfile.QuestProgress qp : prof.activeQuests.values()) {
            QuestDef q = WB.quests.def(qp.id);
            if (q != null && npc.id.equals(q.turnIn) && QuestLogic.activitiesDone(q, qp)) turnIns++;
        }
        boolean hasQuests = !avail.isEmpty() || turnIns > 0 || WB.quests.defs().values().stream().anyMatch(q -> npc.id.equals(q.giver) || npc.id.equals(q.turnIn));
        if (hasQuests) set(22, Items.of(Material.BOOK).name("&b퀘스트").lore("&7수락 가능: &f" + avail.size(), turnIns > 0 ? "&a보고 가능: " + turnIns : "&7보고 가능: 0")
                .glow(turnIns > 0 || !avail.isEmpty()).build(), c -> {
            mode = Mode.QUESTS;
            page = 0;
            refresh();
        });
        if (!npc.teaches.isEmpty()) set(23, Items.of(Material.ENCHANTED_BOOK).name("&d가르침").lore("&7스킬·주문을 배웁니다.").build(), c -> {
            mode = Mode.TEACH;
            refresh();
        });
        int slot = 28;
        for (String s : npc.services) {
            if (slot > 34) break;
            ItemStack icon = serviceIcon(s);
            if (icon == null) continue;
            set(slot++, icon, c -> service(s));
        }
    }

    private ItemStack serviceIcon(String s) {
        return switch (s) {
            case "repair" -> Items.of(Material.ANVIL).name("&e장비 수리").lore("&7손에 든 장비를 완전히 수리합니다.", "&7비용: 손상도 x " + npc.price("repair-per-durability", 0.5) + "G").build();
            case "reinforce" -> Items.of(Material.SMITHING_TABLE).name("&e장비 강화").lore("&7손에 든 장비에 내구성 인챈트를 +1 (최대 III)", "&7비용: " + Text.num((long) npc.price("reinforce-base", 300)) + "G x 단계").build();
            case "rest" -> Items.of(Material.RED_BED).name("&a휴식").lore("&7체력·허기·마나 완전 회복", "&7" + (long) npc.price("rested-minutes", 20) + "분간 경험치 +10%",
                    "&7비용: " + Text.num(Math.round(npc.price("rest", 40) * WB.reputation.buyMultiplier(prof, npc.id))) + "G").build();
            case "bank" -> Items.of(Material.GOLD_BLOCK).name("&6은행 업무").lore("&7입금, 출금, 거래 내역").build();
            case "mailbox" -> Items.of(Material.CHEST).name("&e우편함").build();
            case "market" -> Items.of(Material.EMERALD).name("&a시장 열기").build();
            case "auction" -> Items.of(Material.BELL).name("&6경매장 열기").build();
            case "guild" -> Items.of(Material.WHITE_BANNER).name("&3길드 등록소").lore("&7길드 창설·관리·랭킹").build();
            case "bounty_board" -> Items.of(Material.TARGET).name("&c현상 수배 게시판").lore("&7진행 중인 현상수배범 정보").build();
            case "appraise" -> Items.of(Material.SPYGLASS).name("&b감정").lore("&7손에 든 아이템의 시세를 알려줍니다.").build();
            case "events" -> Items.of(Material.BEACON).name("&e이벤트 소식").build();
            default -> null;
        };
    }

    private void service(String s) {
        switch (s) {
            case "repair" -> WB.npcs.repair(player, npc);
            case "reinforce" -> WB.npcs.reinforce(player, npc);
            case "rest" -> WB.npcs.rest(player, npc);
            case "bank" -> new EconomyMenu(player, this).open();
            case "mailbox" -> new MailboxMenu(player, this).open();
            case "market" -> new MarketMenu(player, this).open();
            case "auction" -> new AuctionMenu(player, this).open();
            case "guild" -> new GuildMenu(player, this).open();
            case "events" -> new WorldEventMenu(player, this).open();
            case "bounty_board" -> {
                boolean any = false;
                for (var a : WB.events.active()) {
                    if (!a.def.id.equals("bounty_target") || a.center == null) continue;
                    any = true;
                    Text.raw(player, Text.c(npc.name) + " &7» &f현상수배범이 &e" + a.center.getBlockX() + ", " + a.center.getBlockZ()
                            + "&f 부근에 있다. 현상금은 &6" + Text.num(a.def.winner.gold) + "G&f. 증표를 가져오면 추가로 사겠네.");
                }
                if (!any) Text.raw(player, Text.c(npc.name) + " &7» &f지금은 수배 중인 녀석이 없군. 계약서라도 보겠나?");
            }
            case "appraise" -> {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    message("&c감정할 아이템을 손에 드세요.");
                    return;
                }
                long avg = WB.market.averageUnitPrice(hand.getType().name());
                long npcPrice = -1;
                for (NpcDef d : WB.npcs.defs().values()) for (NpcDef.ShopEntry e : d.buys) {
                    ItemStack it = RewardService.parseItem(e.item() + ":" + e.amount());
                    if (it != null && it.getType() == hand.getType()) npcPrice = Math.max(npcPrice, e.price() / Math.max(1, e.amount()));
                }
                Text.raw(player, Text.c(npc.name) + " &7» &f" + Text.strip(Items.describe(hand)) + ": 시장 시세 "
                        + (avg < 0 ? "정보 없음" : "개당 " + Text.num(avg) + "G") + ", NPC 매입가 " + (npcPrice < 0 ? "없음" : "개당 약 " + Text.num(npcPrice) + "G"));
            }
            default -> { }
        }
        refresh();
    }

    private void buy() {
        paginate(npc.sells, CONTENT, e -> {
            ItemStack it = RewardService.parseItem(e.item() + ":" + e.amount());
            if (it == null) return Items.of(Material.BARRIER).name("&c잘못된 상품: " + e.item()).build();
            long price = WB.npcs.buyPrice(prof, npc, e);
            ItemMeta meta = it.getItemMeta();
            List<String> lore = meta != null && meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add(Text.c("&8-----------"));
            lore.add(Text.c("&7가격: &6" + Text.num(price) + "G &7/ " + e.amount() + "개"));
            if (e.requires().level > 0) lore.add(Text.c((prof.level >= e.requires().level ? "&a" : "&c") + "필요 레벨 " + e.requires().level));
            lore.add(Text.c("&e좌클릭: 1묶음 구매 / Shift: 5묶음"));
            if (meta != null) {
                meta.setLore(lore);
                it.setItemMeta(meta);
            }
            return it;
        }, (e, c) -> {
            WB.npcs.purchase(player, npc, e, c.shift() ? 5 : 1);
            refresh();
        });
    }

    private void sell() {
        String day = QuestService.dayKey();
        paginate(npc.buys, CONTENT, e -> {
            ItemStack it = RewardService.parseItem(e.item() + ":" + e.amount());
            if (it == null) return Items.of(Material.BARRIER).name("&c잘못된 품목: " + e.item()).build();
            long price = WB.npcs.sellPrice(prof, npc, e);
            int used = (int) prof.counter(day, "npc-sell:" + npc.id + ":" + e.item());
            ItemStack probe = it.clone();
            boolean have = MagicService.hasItem(player, probe);
            ItemMeta meta = it.getItemMeta();
            List<String> lore = new ArrayList<>();
            lore.add(Text.c("&7매입가: &6" + Text.num(price) + "G &7/ " + e.amount() + "개"));
            if (e.dailyLimit() > 0) lore.add(Text.c("&7오늘 판매: " + used + "/" + e.dailyLimit() + " 묶음"));
            lore.add(Text.c(have ? "&a보유 중" : "&c보유량 부족"));
            lore.add(Text.c("&e좌클릭: 1묶음 판매 / Shift: 가능한 만큼"));
            if (meta != null) {
                meta.setLore(lore);
                it.setItemMeta(meta);
            }
            return it;
        }, (e, c) -> {
            WB.npcs.sell(player, npc, e, c.shift() ? 64 : 1);
            refresh();
        });
        set(6, Items.of(Material.GOLD_NUGGET).name("&6오늘 남은 매입 자금: " + Text.num(WB.npcs.treasuryLeft(npc)) + "G")
                .lore("&7NPC 자금은 매일 초기화됩니다.").build(), null);
    }

    private void quests() {
        List<Object> entries = new ArrayList<>();
        for (PlayerProfile.QuestProgress qp : prof.activeQuests.values()) {
            QuestDef q = WB.quests.def(qp.id);
            if (q != null && (npc.id.equals(q.turnIn) || npc.id.equals(q.giver) && q.turnIn == null)) entries.add(qp);
        }
        entries.addAll(WB.quests.available(prof, npc.id));
        entries.addAll(WB.quests.locked(prof, npc.id));
        if (entries.isEmpty()) set(22, Items.of(Material.BARRIER).name("&7지금은 맡길 일이 없네.").build(), null);
        paginate(entries, CONTENT, o -> {
            if (o instanceof PlayerProfile.QuestProgress qp) {
                QuestDef q = WB.quests.def(qp.id);
                boolean ready = QuestLogic.activitiesDone(q, qp);
                List<String> lore = new ArrayList<>();
                for (int i = 0; i < q.objectives.size(); i++) {
                    QuestDef.Objective ob = q.objectives.get(i);
                    int have = qp.progress.getOrDefault(String.valueOf(i), 0);
                    lore.add((have >= ob.amount ? "&a✔ " : "&7▸ ") + ob.description + (ob.deliver ? " &8(전달)" : " &f" + have + "/" + ob.amount));
                }
                lore.add("");
                lore.add(ready ? "&a클릭: 보고하고 보상 받기" : "&7진행 중");
                return Items.of(ready ? Material.WRITABLE_BOOK : Material.BOOK).name((ready ? "&a" : "&b") + q.name).lore(lore).glow(ready).build();
            }
            QuestDef q = (QuestDef) o;
            boolean locked = !q.requires.met(prof);
            List<String> lore = new ArrayList<>();
            lore.add("&8" + QuestDef.typeName(q.type) + " 퀘스트");
            for (String l : q.description) lore.add("&7" + l);
            lore.add("");
            for (QuestDef.Objective ob : q.objectives) lore.add("&7▸ " + ob.description);
            if (q.timeLimitMs > 0) lore.add("&c제한 시간 " + Text.duration(q.timeLimitMs / 1000));
            lore.add("&6보상:");
            for (String r : q.reward.describe()) lore.add("  " + r);
            if (locked) {
                List<String> req = new ArrayList<>();
                q.requires.check(prof, req);
                lore.add("&6조건:");
                lore.addAll(req);
            } else lore.add("&e클릭: 수락");
            return Items.of(locked ? Material.GRAY_DYE : Items.material(q.icon, Material.BOOK)).name((locked ? "&7" : "&e") + q.name).lore(lore).hideAll().build();
        }, (o, c) -> {
            if (o instanceof PlayerProfile.QuestProgress qp) {
                WB.quests.turnIn(prof, player, qp.id, npc.id);
            } else {
                QuestDef q = (QuestDef) o;
                QuestService.AcceptResult r = WB.quests.accept(prof, player, q.id, npc.id);
                switch (r) {
                    case OK -> WB.reputation.changeNpc(prof, npc.id, 1);
                    case REQUIREMENTS -> message("&c아직 이 일을 맡기기엔 이르네. (조건 미충족)");
                    case LIMIT -> message("&c진행 중인 퀘스트가 너무 많습니다.");
                    default -> message("&c수락할 수 없습니다: " + r);
                }
            }
            refresh();
        });
    }

    private void teach() {
        int i = 0;
        for (NpcDef.Teach t : npc.teaches) {
            if (i >= CONTENT.length) break;
            boolean spell = t.kind().equals("spell");
            String name;
            List<String> desc = new ArrayList<>();
            boolean known;
            if (spell) {
                MagicService.SpellDef d = WB.magic.def(t.id());
                if (d == null) continue;
                name = "&d" + d.name;
                desc.addAll(d.description);
                known = prof.spells.contains(d.id);
            } else {
                SkillService.Def d = WB.skills.def(t.id());
                if (d == null) continue;
                name = "&e" + d.name;
                desc.addAll(d.description);
                known = prof.skillRank(d.id) > 0;
            }
            List<String> lore = new ArrayList<>();
            for (String l : desc) lore.add("&7" + l);
            lore.add("");
            lore.add("&7비용: &6" + Text.num(Math.round(t.gold() * WB.reputation.buyMultiplier(prof, npc.id))) + "G");
            if (t.requires().level > 0) lore.add((prof.level >= t.requires().level ? "&a" : "&c") + "필요 레벨 " + t.requires().level);
            lore.add(known ? "&a이미 알고 있음" : "&e클릭: 배우기");
            set(CONTENT[i++], Items.of(spell ? Material.ENCHANTED_BOOK : Material.BOOK).name(name).lore(lore).glow(!known).build(), c -> {
                WB.npcs.teach(player, npc, t);
                refresh();
            });
        }
    }
}
