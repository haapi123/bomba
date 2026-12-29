package com.betterloka.duel;

import java.util.regex.Pattern;

/**
 * Reading Loka's duel lines, in plain Java so it is tested outside the game.
 *
 * <p>The one that matters is {@code Match Ready! [Click to join]}, the line a found duel is announced
 * with. It has to be the whole line: Loka sends player chat as system messages too, so somebody typing
 * the same words shows up as {@code Name: Match Ready! [Click to join]} — and must not start
 * a duel for anyone.
 */
public final class DuelMessages {
    private static final Pattern MATCH_READY =
            Pattern.compile("(?i)^match ready!?\\s*(\\[?\\s*click to join\\s*]?)?\\s*$");

    private DuelMessages() {
    }

    public static boolean isMatchReady(String line) {
        return line != null && MATCH_READY.matcher(line.strip()).matches();
    }
}
