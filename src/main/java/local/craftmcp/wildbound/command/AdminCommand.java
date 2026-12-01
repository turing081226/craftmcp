package local.craftmcp.wildbound.command;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.ProficiencyKeys;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.npc.NpcDef;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.quest.QuestDef;
import local.craftmcp.wildbound.storage.Database;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** /rpg - administration, content management, demo setup and diagnostics. */
public final class AdminCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("help", "reload", "info", "setlevel", "givexp", "setattr", "points", "setprof", "profession",
            "skill", "spell", "trait", "quest", "gold", "rep", "item", "npc", "event", "demo", "mana", "cooldowns", "save", "backup", "selftest", "status");

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!s.hasPermission("wildbound.admin")) {
            Text.send(s, "&c권한이 없습니다.");
            return true;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) {
            help(s);
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        try {
            switch (sub) {
                case "reload" -> {
                    WB.plugin.reloadContent();
                    Text.send(s, "&a설정을 다시 불러왔습니다." + (WB.config.warnings().isEmpty() ? "" : " &e경고 " + WB.config.warnings().size() + "건:"));
                    for (String w : WB.config.warnings()) Text.raw(s, "&e - " + w);
                    audit(s, "reload", "");
                }
                case "save" -> {
                    WB.profiles.saveAll();
                    WB.guilds.saveDirty();
                    Text.send(s, "&a모든 데이터 저장을 요청했습니다.");
                }
                case "backup" -> WB.db.onlineBackup(new File(WB.plugin.getDataFolder(), "backups")).thenAccept(f ->
                        Bukkit.getScheduler().runTask(WB.plugin, () -> Text.send(s, "&a백업 완료: " + f.getName())));
                case "selftest" -> new SelfTest(s).run();
                case "status" -> status(s);
                case "npc" -> npc(s, a);
                case "event" -> event(s, a);
                case "demo" -> demo(s, a);
                default -> playerSub(s, sub, a);
            }
        } catch (RuntimeException ex) {
            Text.send(s, "&c오류: " + ex.getMessage());
            ex.printStackTrace();
        }
        return true;
    }

    private void help(CommandSender s) {
        Text.raw(s, "&8&m------&r &6Wildbound 관리자 &8&m------");
        Text.raw(s, "&e/rpg reload|save|backup|status|selftest");
        Text.raw(s, "&e/rpg info <플레이어>");
        Text.raw(s, "&e/rpg setlevel|givexp <플레이어> <값>");
        Text.raw(s, "&e/rpg setattr <플레이어> <STR..WIL> <값>  &7/rpg points <플레이어> attr|skill <n>");
        Text.raw(s, "&e/rpg setprof <플레이어> <MINING..> <레벨>");
        Text.raw(s, "&e/rpg profession|skill|spell|trait <플레이어> grant|remove <id>");
        Text.raw(s, "&e/rpg quest <플레이어> start|complete|reset <id>");
        Text.raw(s, "&e/rpg gold <플레이어> give|take|set <금액>  &7/rpg rep <플레이어> <TYPE> <delta>");
        Text.raw(s, "&e/rpg item <플레이어> <custom_id> [수량]  &7/rpg mana|cooldowns <플레이어>");
        Text.raw(s, "&e/rpg npc spawn|remove|list|tp <id>  &7/rpg event start|stop|list [id]");
        Text.raw(s, "&e/rpg demo setup  &7(현재 위치 주변에 모든 NPC 배치)  &e/rpg demo kit <플레이어>");
    }

    private void audit(CommandSender s, String action, String detail) {
        WB.db.audit(s.getName(), action, detail);
    }

    private void status(CommandSender s) {
        Text.raw(s, "&6Wildbound " + WB.plugin.getDescription().getVersion());
        Text.raw(s, "&7DB schema v" + WB.db.schemaVersion() + " · 온라인 프로필 " + WB.profiles.all().size());
        Text.raw(s, "&7시장 " + WB.market.activeCount() + " · 경매 " + WB.auction.activeCount() + " · 거래 세션 " + WB.trade.activeSessions());
        Text.raw(s, "&7길드 " + WB.guilds.all().size() + " · NPC 배치 " + WB.npcs.placements().size() + " · 이벤트 " + WB.events.active().size());
        Text.raw(s, "&7콘텐츠: 직업 " + WB.professions.defs().size() + ", 특성 " + WB.traits.defs().size() + ", 스킬 " + WB.skills.defs().size()
                + ", 주문 " + WB.magic.defs().size() + ", 퀘스트 " + WB.quests.defs().size() + ", 업적 " + WB.achievements.defs().size()
                + ", NPC " + WB.npcs.defs().size() + ", 이벤트 " + WB.events.defs().size());
        Text.raw(s, "&7안티어뷰즈 추적 키 " + WB.activity.guard().trackedKeys());
    }

    private void npc(CommandSender s, String[] a) {
        if (a.length < 2) {
            Text.send(s, "&e/rpg npc spawn|remove|list|tp <id>");
            return;
        }
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                for (NpcDef d : WB.npcs.defs().values()) {
                    Location l = WB.npcs.placements().get(d.id);
                    Text.raw(s, "&e" + d.id + " &7(" + d.role + ") " + Text.c(d.name) + " &8" + (l == null ? "미배치" : l.getWorld().getName() + " " + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ()));
                }
            }
            case "spawn" -> {
                if (!(s instanceof Player p) || a.length < 3) {
                    Text.send(s, "&c게임 안에서 /rpg npc spawn <id>");
                    return;
                }
                Text.send(s, WB.npcs.place(a[2], p.getLocation()) ? "&aNPC를 배치했습니다." : "&c알 수 없는 NPC: " + a[2]);
                audit(s, "npc-spawn", a[2]);
            }
            case "remove" -> {
                Text.send(s, a.length >= 3 && WB.npcs.remove(a[2]) ? "&aNPC를 제거했습니다." : "&c배치되지 않은 NPC입니다.");
                audit(s, "npc-remove", a.length >= 3 ? a[2] : "");
            }
            case "tp" -> {
                Location l = a.length >= 3 ? WB.npcs.placements().get(a[2].toLowerCase(Locale.ROOT)) : null;
                if (s instanceof Player p && l != null) p.teleport(l.clone().add(1, 0, 0));
                else Text.send(s, "&c배치되지 않은 NPC입니다.");
            }
            default -> Text.send(s, "&e/rpg npc spawn|remove|list|tp <id>");
        }
    }

    private void event(CommandSender s, String[] a) {
        if (a.length < 2 || a[1].equalsIgnoreCase("list")) {
            Text.raw(s, "&e이벤트: &f" + String.join(", ", WB.events.defs().keySet()));
            WB.events.active().forEach(e -> Text.raw(s, "&a진행 중: " + e.def.id + " &7" + e.progressText()));
            return;
        }
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "start" -> {
                if (a.length < 3) {
                    Text.send(s, "&e/rpg event start <id> [플레이어]");
                    return;
                }
                Player near = a.length >= 4 ? Bukkit.getPlayerExact(a[3]) : s instanceof Player p ? p : null;
                var ev = WB.events.start(a[2], near);
                Text.send(s, ev == null ? "&c시작할 수 없습니다 (알 수 없는 id, 이미 진행 중, 또는 온라인 플레이어 없음)" : "&a이벤트 시작: " + ev.def.name);
                audit(s, "event-start", a[2]);
            }
            case "stop" -> {
                boolean ok = WB.events.stop(a.length >= 3 ? a[2] : null);
                Text.send(s, ok ? "&a이벤트를 중단했습니다." : "&c진행 중이 아닙니다.");
            }
            default -> Text.send(s, "&e/rpg event start|stop|list [id]");
        }
    }

    private void demo(CommandSender s, String[] a) {
        if (a.length >= 2 && a[1].equalsIgnoreCase("setup")) {
            if (!(s instanceof Player p)) {
                Text.send(s, "&c게임 안에서 실행하세요.");
                return;
            }
            List<NpcDef> list = new ArrayList<>();
            for (NpcDef d : WB.npcs.defs().values()) if (d.role != NpcDef.Role.CARAVAN && d.role != NpcDef.Role.LOST_EXPLORER) list.add(d);
            Location c = p.getLocation();
            double r = 6;
            for (int i = 0; i < list.size(); i++) {
                double ang = 2 * Math.PI * i / list.size();
                Location l = c.clone().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
                l = l.getWorld().getHighestBlockAt(l).getLocation().add(0.5, 1, 0.5);
                l.setDirection(c.toVector().subtract(l.toVector()));
                WB.npcs.place(list.get(i).id, l);
            }
            Text.send(s, "&a시연용 NPC " + list.size() + "명을 주변에 배치했습니다.");
            audit(s, "demo-setup", c.toString());
            return;
        }
        if (a.length >= 3 && a[1].equalsIgnoreCase("kit")) {
            Player t = Bukkit.getPlayerExact(a[2]);
            if (t == null) {
                Text.send(s, "&c접속 중인 플레이어가 아닙니다.");
                return;
            }
            t.getInventory().addItem(WB.items.create("arcane_focus", 1), WB.items.create("mana_tonic", 3), new ItemStack(org.bukkit.Material.IRON_PICKAXE),
                    new ItemStack(org.bukkit.Material.IRON_AXE), new ItemStack(org.bukkit.Material.BREAD, 16), new ItemStack(org.bukkit.Material.SHIELD),
                    new ItemStack(org.bukkit.Material.LAPIS_LAZULI, 32), new ItemStack(org.bukkit.Material.BLAZE_POWDER, 8),
                    new ItemStack(org.bukkit.Material.AMETHYST_SHARD, 8), new ItemStack(org.bukkit.Material.WHEAT_SEEDS, 16));
            Text.send(s, "&a시연 키트를 지급했습니다.");
            return;
        }
        Text.send(s, "&e/rpg demo setup | /rpg demo kit <플레이어>");
    }

    private void playerSub(CommandSender s, String sub, String[] a) {
        if (!SUBS.contains(sub)) {
            help(s);
            return;
        }
        if (a.length < 2) {
            Text.send(s, "&c플레이어를 지정하세요.");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[1]);
        PlayerProfile p = t == null ? null : WB.profiles.get(t);
        if (p == null) {
            Text.send(s, "&c접속 중인 플레이어가 아닙니다: " + a[1]);
            return;
        }
        String detail = String.join(" ", a);
        switch (sub) {
            case "info" -> {
                Text.raw(s, "&6" + p.name + " &7Lv." + p.level + " xp " + Text.num(p.xp) + " total " + Text.num(p.totalXp) + " gold " + p.gold + " bank " + p.bank);
                Text.raw(s, "&7attrs " + p.attributes + " pts " + p.attributePoints + " sp " + p.skillPoints);
                Text.raw(s, "&7prof " + p.proficiencies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue().level).collect(Collectors.joining(",")));
                Text.raw(s, "&7professions " + p.professions + " offers " + p.professionOffers.keySet() + " traits " + p.traits + " active " + p.activeTraits);
                Text.raw(s, "&7skills " + p.skills + " spells " + p.spells + " hotbar " + p.hotbar);
                Text.raw(s, "&7quests " + p.activeQuests.keySet() + " done " + p.questCompletions);
                Text.raw(s, "&7achievements " + p.achievements.size() + " discoveries " + p.discoveries.size() + " rep " + p.reputation + " guild " + p.guildId);
            }
            case "setlevel" -> {
                int lvl = Integer.parseInt(a[2]);
                while (p.level < lvl && p.level < WB.leveling.maxLevel) WB.progression.grantXp(p, t, WB.leveling.xpToNext(p.level) - p.xp + 0.01, "admin");
                if (lvl < p.level) {
                    p.level = Math.max(1, lvl);
                    p.xp = 0;
                }
                WB.stats.invalidate(p);
                Text.send(s, "&a레벨 설정: " + p.level);
            }
            case "givexp" -> {
                WB.progression.grantXp(p, t, Double.parseDouble(a[2]), "admin");
                Text.send(s, "&a경험치 지급 완료 (Lv." + p.level + ")");
            }
            case "setattr" -> {
                String attr = a[2].toUpperCase(Locale.ROOT);
                if (!ProficiencyKeys.ATTRIBUTES.contains(attr)) {
                    Text.send(s, "&c능력치: STR DEX VIT INT PER WIL");
                    return;
                }
                p.attributes.put(attr, Math.max(0, Math.min(WB.stats.calculator().maxPerAttribute(), Integer.parseInt(a[3]))));
                WB.stats.invalidate(p);
                WB.activity.markDirty(p.uuid);
                Text.send(s, "&a" + attr + " = " + p.attr(attr));
            }
            case "points" -> {
                int n = Integer.parseInt(a[3]);
                if (a[2].equalsIgnoreCase("skill")) p.skillPoints += n;
                else p.attributePoints += n;
                Text.send(s, "&a포인트 지급 완료");
            }
            case "setprof" -> {
                String k = a[2].toUpperCase(Locale.ROOT);
                if (!ProficiencyKeys.ALL.contains(k)) {
                    Text.send(s, "&c숙련도: " + ProficiencyKeys.ALL);
                    return;
                }
                PlayerProfile.ProfProgress pp = p.prof(k);
                pp.level = Math.max(1, Math.min(WB.leveling.profMaxLevel, Integer.parseInt(a[3])));
                pp.xp = 0;
                WB.stats.invalidate(p);
                WB.activity.markDirty(p.uuid);
                Text.send(s, "&a" + k + " 숙련도 = " + pp.level);
            }
            case "profession" -> {
                String id = a[3].toLowerCase(Locale.ROOT);
                if (a[2].equalsIgnoreCase("grant")) {
                    ProfessionService.Result r = WB.professions.accept(p, t, id, true);
                    Text.send(s, "&a결과: " + r);
                } else Text.send(s, WB.professions.leave(p, t, id) ? "&a제거했습니다." : "&c보유하지 않은 직업");
            }
            case "skill" -> {
                String id = a[3].toLowerCase(Locale.ROOT);
                if (a[2].equalsIgnoreCase("grant")) Text.send(s, WB.skills.learn(p, t, id, "admin", true) ? "&a습득" : "&c실패 (없는 스킬 또는 이미 보유)");
                else {
                    p.skills.remove(id);
                    WB.skills.unbind(p, "skill:" + id);
                    WB.stats.invalidate(p);
                    Text.send(s, "&a제거");
                }
            }
            case "spell" -> {
                String id = a[3].toLowerCase(Locale.ROOT);
                if (a[2].equalsIgnoreCase("grant")) Text.send(s, WB.magic.learn(p, t, id, "admin") ? "&a습득" : "&c실패");
                else {
                    p.spells.remove(id);
                    WB.skills.unbind(p, "spell:" + id);
                    Text.send(s, "&a제거");
                }
            }
            case "trait" -> {
                String id = a[3].toLowerCase(Locale.ROOT);
                if (WB.traits.def(id) == null) {
                    Text.send(s, "&c알 수 없는 특성");
                    return;
                }
                if (a[2].equalsIgnoreCase("grant")) {
                    p.traits.add(id);
                    WB.traits.toggle(p, id, true);
                } else {
                    p.traits.remove(id);
                    p.activeTraits.remove(id);
                }
                WB.stats.invalidate(p);
                Text.send(s, "&a특성 " + a[2] + ": " + id);
            }
            case "quest" -> {
                String id = a[3].toLowerCase(Locale.ROOT);
                QuestDef q = WB.quests.def(id);
                if (q == null) {
                    Text.send(s, "&c알 수 없는 퀘스트");
                    return;
                }
                switch (a[2].toLowerCase(Locale.ROOT)) {
                    case "start" -> {
                        p.activeQuests.put(q.id, new PlayerProfile.QuestProgress(q.id, System.currentTimeMillis(), 0));
                        Text.send(s, "&a퀘스트 시작: " + q.name);
                    }
                    case "complete" -> {
                        if (!p.activeQuests.containsKey(q.id)) p.activeQuests.put(q.id, new PlayerProfile.QuestProgress(q.id, System.currentTimeMillis(), 0));
                        Text.send(s, WB.quests.complete(p, t, q.id) ? "&a완료 처리" : "&c실패");
                    }
                    case "reset" -> {
                        p.activeQuests.remove(q.id);
                        p.questLastCompleted.remove(q.id);
                        p.questCompletions.remove(q.id);
                        Text.send(s, "&a초기화");
                    }
                    default -> Text.send(s, "&e/rpg quest <플레이어> start|complete|reset <id>");
                }
            }
            case "gold" -> {
                long v = Long.parseLong(a[3]);
                switch (a[2].toLowerCase(Locale.ROOT)) {
                    case "give" -> WB.economy.deposit(p, v, "admin:" + s.getName());
                    case "take" -> WB.economy.withdraw(p, Math.min(v, p.gold), "admin:" + s.getName());
                    case "set" -> {
                        if (v > p.gold) WB.economy.deposit(p, v - p.gold, "admin-set:" + s.getName());
                        else WB.economy.withdraw(p, p.gold - v, "admin-set:" + s.getName());
                    }
                    default -> {
                        Text.send(s, "&e/rpg gold <플레이어> give|take|set <금액>");
                        return;
                    }
                }
                Text.send(s, "&a" + p.name + " Gold = " + p.gold);
            }
            case "rep" -> {
                int applied = WB.reputation.change(p, t, a[2], Integer.parseInt(a[3]), "admin", true);
                Text.send(s, "&a" + a[2].toUpperCase(Locale.ROOT) + " " + (applied >= 0 ? "+" : "") + applied + " → " + p.rep(a[2].toUpperCase(Locale.ROOT)));
            }
            case "item" -> {
                int n = a.length >= 4 ? Integer.parseInt(a[3]) : 1;
                ItemStack it = WB.items.create(a[2].toLowerCase(Locale.ROOT), n);
                if (it == null) {
                    Text.send(s, "&c아이템: " + WB.items.all().keySet());
                    return;
                }
                t.getInventory().addItem(it);
                Text.send(s, "&a지급 완료");
            }
            case "mana" -> {
                p.mana = WB.magic.maxMana(p);
                Text.send(s, "&a마나 회복");
            }
            case "cooldowns" -> {
                WB.skills.clearCooldowns(t.getUniqueId());
                Text.send(s, "&a재사용 대기 초기화");
            }
            default -> help(s);
        }
        audit(s, sub, detail);
        WB.activity.markDirty(p.uuid);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> opts = new ArrayList<>();
        if (a.length == 1) opts.addAll(SUBS);
        else if (a.length == 2) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "npc" -> opts.addAll(List.of("spawn", "remove", "list", "tp"));
                case "event" -> opts.addAll(List.of("start", "stop", "list"));
                case "demo" -> opts.addAll(List.of("setup", "kit"));
                default -> Bukkit.getOnlinePlayers().forEach(p -> opts.add(p.getName()));
            }
        } else if (a.length == 3) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "npc" -> opts.addAll(WB.npcs.defs().keySet());
                case "event" -> opts.addAll(WB.events.defs().keySet());
                case "demo" -> Bukkit.getOnlinePlayers().forEach(p -> opts.add(p.getName()));
                case "setattr" -> opts.addAll(ProficiencyKeys.ATTRIBUTES);
                case "setprof" -> opts.addAll(ProficiencyKeys.ALL);
                case "points" -> opts.addAll(List.of("attr", "skill"));
                case "profession", "skill", "spell", "trait" -> opts.addAll(List.of("grant", "remove"));
                case "quest" -> opts.addAll(List.of("start", "complete", "reset"));
                case "gold" -> opts.addAll(List.of("give", "take", "set"));
                case "rep" -> opts.addAll(List.of("TRUST", "HONOR", "FAME", "NOTORIETY", "GUILD"));
                case "item" -> opts.addAll(WB.items.all().keySet());
                default -> { }
            }
        } else if (a.length == 4) {
            Map<String, java.util.Collection<String>> ids = Map.of("profession", WB.professions.defs().keySet(), "skill", WB.skills.defs().keySet(),
                    "spell", WB.magic.defs().keySet(), "trait", WB.traits.defs().keySet(), "quest", WB.quests.defs().keySet());
            java.util.Collection<String> c = ids.get(a[0].toLowerCase(Locale.ROOT));
            if (c != null) opts.addAll(c);
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        return opts.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).sorted().collect(Collectors.toList());
    }

    static String args(String[] a, int from) { return String.join(" ", Arrays.copyOfRange(a, from, a.length)); }
}
