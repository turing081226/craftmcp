package local.craftmcp.presentation;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** {@code /present <start|next|prev|goto|end|status|remote|reload|rebuild|preview>} */
final class PresentCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("start", "next", "prev", "goto", "end", "status", "remote", "reload", "rebuild", "preview");

    private final PresentationHallPlugin plugin;
    private final Presentation presentation;
    private final Hall hall;
    private final SlideDeck deck;

    PresentCommand(PresentationHallPlugin plugin, Presentation presentation, Hall hall, SlideDeck deck) {
        this.plugin = plugin;
        this.presentation = presentation;
        this.hall = hall;
        this.deck = deck;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "status" : args[0].toLowerCase();
        switch (sub) {
            case "start" -> {
                if (presentation.active()) sender.sendMessage(msg("이미 발표가 진행 중입니다. /present end 로 끝낼 수 있습니다.", NamedTextColor.RED));
                else presentation.start(sender);
            }
            case "next" -> presentation.next(sender);
            case "prev" -> presentation.prev(sender);
            case "goto" -> {
                Integer n = number(sender, args);
                if (n != null) presentation.go(sender, n - 1);
            }
            case "end" -> presentation.end(sender);
            case "status" -> sender.sendMessage(msg(presentation.active()
                    ? "발표 진행 중: 슬라이드 " + (presentation.index() + 1) + " / " + deck.size()
                    : "대기 중: 슬라이드 " + deck.size() + "장 (" + deck.folder().getPath() + ")" + (deck.ready() ? "" : " · 준비 중"), NamedTextColor.YELLOW));
            case "remote" -> {
                if (sender instanceof Player p) {
                    presentation.giveRemote(p);
                    sender.sendMessage(msg("발표 리모컨을 지급했습니다. 우클릭: 다음, 좌클릭: 이전", NamedTextColor.GREEN));
                } else sender.sendMessage(msg("플레이어만 리모컨을 받을 수 있습니다.", NamedTextColor.RED));
            }
            case "reload" -> {
                plugin.reloadConfig();
                deck.reload(() -> sender.sendMessage(msg("슬라이드를 다시 읽었습니다: " + deck.size() + "장", NamedTextColor.GREEN)));
            }
            case "rebuild" -> {
                if (presentation.active()) {
                    sender.sendMessage(msg("발표 중에는 다시 지을 수 없습니다. 먼저 /present end 를 실행하세요.", NamedTextColor.RED));
                    break;
                }
                hall.build(hall.openWorld(), presentation);
                sender.sendMessage(msg("시청각실을 다시 지었습니다.", NamedTextColor.GREEN));
            }
            case "preview" -> {
                Integer n = number(sender, args);
                if (n == null) break;
                try {
                    File f = deck.writePreview(n - 1);
                    sender.sendMessage(msg("변환 미리보기를 저장했습니다: " + f.getPath(), NamedTextColor.GREEN));
                } catch (IOException e) {
                    sender.sendMessage(msg("미리보기를 만들 수 없습니다: " + e.getMessage(), NamedTextColor.RED));
                }
            }
            default -> sender.sendMessage(msg("사용법: /present <" + String.join("|", SUBS) + ">", NamedTextColor.RED));
        }
        return true;
    }

    private Integer number(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(msg("슬라이드 번호를 입력하세요 (1~" + deck.size() + ").", NamedTextColor.RED));
            return null;
        }
        try {
            return Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            sender.sendMessage(msg("숫자가 아닙니다: " + args[1], NamedTextColor.RED));
            return null;
        }
    }

    private static Component msg(String text, NamedTextColor color) {
        return Component.text("[발표] ", NamedTextColor.GOLD).append(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return SUBS.stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        if (args.length == 2 && (args[0].equalsIgnoreCase("goto") || args[0].equalsIgnoreCase("preview")))
            return IntStream.rangeClosed(1, deck.size()).mapToObj(String::valueOf).filter(s -> s.startsWith(args[1])).toList();
        return new ArrayList<>();
    }
}
