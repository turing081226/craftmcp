package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.quest.QuestDef;
import local.craftmcp.wildbound.quest.QuestLogic;
import local.craftmcp.wildbound.quest.QuestService;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Quest journal: active (track / abandon), available board quests (accept), locked goals and history. */
public final class QuestMenu extends Menu {
    enum Tab { ACTIVE, AVAILABLE, LOCKED, COMPLETED }

    private Tab tab = Tab.ACTIVE;

    public QuestMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8퀘스트"; }

    @Override
    protected void build() {
        border();
        WB.quests.refreshBoards(prof);
        tab(1, Tab.ACTIVE, Material.WRITABLE_BOOK, "진행 중 (" + prof.activeQuests.size() + "/" + WB.quests.maxActive() + ")");
        tab(3, Tab.AVAILABLE, Material.BOOK, "수락 가능 (" + WB.quests.available(prof, null).size() + ")");
        tab(5, Tab.LOCKED, Material.GRAY_DYE, "잠김");
        tab(7, Tab.COMPLETED, Material.ENCHANTED_BOOK, "완료 기록");
        switch (tab) {
            case ACTIVE -> {
                List<PlayerProfile.QuestProgress> list = new ArrayList<>(prof.activeQuests.values());
                paginate(list, CONTENT, this::activeIcon, (qp, c) -> {
                    if (c.shift() && c.right()) {
                        WB.quests.abandon(prof, player, qp.id);
                        refresh();
                    } else {
                        QuestDef q = WB.quests.def(qp.id);
                        if (q != null) describe(q, qp);
                    }
                });
            }
            case AVAILABLE -> paginate(WB.quests.available(prof, null), CONTENT, q -> defIcon(q, "&e클릭: 수락"), (q, c) -> {
                QuestService.AcceptResult r = WB.quests.accept(prof, player, q.id, null);
                if (r != QuestService.AcceptResult.OK) message("&c수락할 수 없습니다: " + r);
                refresh();
            });
            case LOCKED -> paginate(WB.quests.locked(prof, null), CONTENT, q -> defIcon(q, null), null);
            case COMPLETED -> {
                List<String> ids = new ArrayList<>(prof.questCompletions.keySet());
                paginate(ids, CONTENT, id -> {
                    QuestDef q = WB.quests.def(id);
                    return Items.of(Material.ENCHANTED_BOOK).name("&a" + (q == null ? id : q.name))
                            .lore("&7완료 횟수: " + prof.questCompletions.get(id),
                                    "&7마지막 완료: " + Text.duration((System.currentTimeMillis() - prof.questLastCompleted.getOrDefault(id, 0L)) / 1000) + " 전").build();
                }, null);
            }
        }
    }

    private void tab(int slot, Tab t, Material m, String name) {
        set(slot, Items.of(m).name((tab == t ? "&a▶ " : "&7") + name).glow(tab == t).build(), c -> {
            tab = t;
            page = 0;
            refresh();
        });
    }

    private ItemStack activeIcon(PlayerProfile.QuestProgress qp) {
        QuestDef q = WB.quests.def(qp.id);
        if (q == null) return Items.of(Material.BARRIER).name("&c알 수 없는 퀘스트: " + qp.id).build();
        List<String> lore = new ArrayList<>();
        lore.add("&8" + QuestDef.typeName(q.type) + " 퀘스트");
        for (String l : q.description) lore.add("&7" + l);
        lore.add("");
        for (int i = 0; i < q.objectives.size(); i++) {
            QuestDef.Objective o = q.objectives.get(i);
            int have = qp.progress.getOrDefault(String.valueOf(i), 0);
            boolean done = have >= o.amount;
            lore.add((done ? "&a✔ " : "&7▸ ") + o.description + " &f" + (o.deliver ? "(NPC에게 전달)" : have + "/" + o.amount));
        }
        lore.add("&7" + Text.bar(QuestLogic.progress(q, qp), 20, "&b", "&8"));
        String rem = WB.quests.remaining(qp);
        if (rem != null) lore.add("&c남은 시간: " + rem);
        if (q.turnIn != null) lore.add("&e보고: " + WB.npcs.displayName(q.turnIn));
        lore.add("");
        lore.add("&6보상:");
        for (String r : q.reward.describe()) lore.add("  " + r);
        lore.add("");
        lore.add("&7클릭: 채팅으로 상세 보기");
        lore.add("&cShift+우클릭: 포기" + (q.type == QuestDef.Type.CONTRACT ? " &4(평판 하락)" : ""));
        return Items.of(Items.material(q.icon, Material.WRITABLE_BOOK)).name("&b" + q.name).lore(lore).glow(qp.complete).hideAll().build();
    }

    private ItemStack defIcon(QuestDef q, String action) {
        List<String> lore = new ArrayList<>();
        lore.add("&8" + QuestDef.typeName(q.type) + " 퀘스트" + (q.giver != null ? " · 의뢰인: " + WB.npcs.displayName(q.giver) : ""));
        for (String l : q.description) lore.add("&7" + l);
        lore.add("");
        for (QuestDef.Objective o : q.objectives) lore.add("&7▸ " + o.description);
        if (q.timeLimitMs > 0) lore.add("&c제한 시간: " + Text.duration(q.timeLimitMs / 1000));
        lore.add("");
        lore.add("&6보상:");
        for (String r : q.reward.describe()) lore.add("  " + r);
        if (!q.requires.isEmpty()) {
            lore.add("&6조건:");
            List<String> req = new ArrayList<>();
            q.requires.check(prof, req);
            lore.addAll(req);
        }
        if (action != null) {
            lore.add("");
            lore.add(action);
        }
        return Items.of(Items.material(q.icon, Material.BOOK)).name("&e" + q.name).lore(lore).hideAll().build();
    }

    private void describe(QuestDef q, PlayerProfile.QuestProgress qp) {
        Text.raw(player, "&8&m------&r &b" + q.name + " &8&m------");
        for (String l : q.description) Text.raw(player, "&7" + l);
        for (int i = 0; i < q.objectives.size(); i++) {
            QuestDef.Objective o = q.objectives.get(i);
            int have = qp.progress.getOrDefault(String.valueOf(i), 0);
            Text.raw(player, (have >= o.amount ? "&a✔ " : "&7▸ ") + o.description + " &f" + have + "/" + o.amount);
        }
        if (q.turnIn != null) Text.raw(player, "&e완료 보고: " + WB.npcs.displayName(q.turnIn));
    }
}
