package pl.robrun;

import java.time.Duration;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;

/** Teksty: skróty do MiniMessage i formatowanie kwot. */
final class Msg {
    private Msg() {}

    private static final MiniMessage MM = MiniMessage.miniMessage();
    static final String PREFIX = "<gradient:#ff4d4d:#ffb347><b>ROB RUN</b></gradient> <dark_gray>» <gray>";

    static Component mm(String s) { return MM.deserialize(s); }

    /** Dla nazw i opisów przedmiotów: bez domyślnej kursywy. */
    static Component flat(String s) { return mm(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE); }

    static String esc(String s) { return MM.escapeTags(s); }

    static void send(Audience a, String s) { a.sendMessage(mm(PREFIX + s)); }

    static void error(Audience a, String s) { a.sendMessage(mm(PREFIX + "<red>" + s)); }

    static void title(Audience a, String big, String small, double seconds) {
        a.showTitle(Title.title(mm(big), mm(small), Title.Times.times(Duration.ofMillis(150),
                Duration.ofMillis((long) (seconds * 1000)), Duration.ofMillis(400))));
    }

    static String money(long v) {
        StringBuilder sb = new StringBuilder(Long.toString(Math.abs(v)));
        for (int i = sb.length() - 3; i > 0; i -= 3) sb.insert(i, ' ');
        return (v < 0 ? "-" : "") + sb + " $";
    }

    static String time(long seconds) {
        seconds = Math.max(0, seconds);
        if (seconds >= 86400) return seconds / 86400 + " d " + seconds % 86400 / 3600 + " h";
        if (seconds >= 3600) return seconds / 3600 + " h " + seconds % 3600 / 60 + " min";
        return seconds >= 60 ? seconds / 60 + " min " + seconds % 60 + " s" : seconds + " s";
    }
}
