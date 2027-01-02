package pl.robrun;

import java.util.Collection;
import java.util.Set;

/** Zasady gry zapisane jako czysta matematyka — bez Bukkita, więc da się je testować bez serwera. */
public final class Rules {
    private Rules() {}

    public static final int MAX_NOTORIETY = 5;
    public static final int MAX_PARTY = 3;
    public static final int MAX_CLAN = 100;
    private static final double[] HEAT = {0, 12, 30, 60, 110};
    private static final int[] SALE = {0, 10, 20, 35, 50};
    private static final int[] CARGO = {0, 5, 10, 15, 25};

    /** Solo startuje z 4 poziomem rozgłosu, duet z 2, trójka z 1. */
    public static int startNotoriety(int partySize) {
        return partySize <= 1 ? 4 : partySize == 2 ? 2 : 1;
    }

    public static double heatFor(int notoriety) {
        return HEAT[Math.clamp(notoriety, 1, MAX_NOTORIETY) - 1];
    }

    public static int notoriety(double heat) {
        int level = 1;
        for (int i = 0; i < HEAT.length; i++) if (heat >= HEAT[i]) level = i + 1;
        return level;
    }

    public static int saleBonus(int notoriety) {
        return notoriety < 1 ? 0 : SALE[Math.min(notoriety, 5) - 1];
    }

    public static int cargoBonus(int notoriety) {
        return notoriety < 1 ? 0 : CARGO[Math.min(notoriety, 5) - 1];
    }

    public static long withBonus(long value, int percent) {
        return value + value * percent / 100;
    }

    /** Rajd federalny: rok odsiadki za każde 500 000 $ majątku, minimum 1, maksimum 40. */
    public static int jailYears(long assets) {
        return (int) Math.clamp(assets / 500_000L, 1, 40);
    }

    public static int defence(int base, Collection<Integer> fuses) {
        return base + fuses.stream().mapToInt(Integer::intValue).sum();
    }

    public static int decodersNeeded(int defence, int power) {
        return (defence + power - 1) / power;
    }

    /** Kolejne śmierci na służbie wydłużają powrót. */
    public static int policeRespawnSeconds(int deaths) {
        return Math.min(60, 10 * Math.max(1, deaths));
    }

    // --- Ruletka: europejskie koło 0-36 ---
    private static final Set<Integer> RED =
            Set.of(1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36);

    public static boolean isRed(int n) {
        return RED.contains(n);
    }

    /** Ile żetonów wraca razem ze stawką (0 = przegrana). Zakłady: n17, red, black, even, odd, low, high, d1-3, c1-3. */
    public static int rouletteReturn(String bet, int n) {
        if (bet.startsWith("n")) return Integer.parseInt(bet.substring(1)) == n ? 36 : 0;
        if (n == 0) return 0;
        return switch (bet) {
            case "red" -> isRed(n) ? 2 : 0;
            case "black" -> isRed(n) ? 0 : 2;
            case "even" -> n % 2 == 0 ? 2 : 0;
            case "odd" -> n % 2 == 1 ? 2 : 0;
            case "low" -> n <= 18 ? 2 : 0;
            case "high" -> n >= 19 ? 2 : 0;
            case "d1", "d2", "d3" -> (n - 1) / 12 == bet.charAt(1) - '1' ? 3 : 0;
            case "c1", "c2", "c3" -> (n - 1) % 3 == bet.charAt(1) - '1' ? 3 : 0;
            default -> 0;
        };
    }
}
