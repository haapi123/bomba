package pl.robrun;

import org.bukkit.Location;
import org.bukkit.World;

/** Interaktywne miejsce na mapie. {@code data} to zwykle id celu napadu. */
record Point(Type type, String data, int x, int y, int z, float yaw) {
    enum Type {
        CABINET(true), REGISTER(true), SMALL_SAFE(true), BIG_SAFE(true), ALARM(true), COMPUTER(true), JEWEL(true),
        EXHIBIT(true), RACK(true), EVIDENCE(true), DEPOSIT(true), CASH_PALLET(true), GOLD(true), CARGO(true),
        DOOR_LOCK(true), DOOR_ROOM(true), DOOR_CARD(true), DOOR_ID(true), DOOR_VAULT(true),
        ATM(false), PARKING(false), SUSPICIOUS(false), ROULETTE(false), PLOT(false), SETTLEMENT(false), SIGN(false),
        CELL(false), STAFF(true), BANKER(false), POLICE_DESK(false), LENNY(false), FENCE(false), SMUGGLER(false);
        /** Należy do celu napadu (i wraca po czasie). */
        final boolean heist;
        Type(boolean heist) { this.heist = heist; }

        boolean door() { return name().startsWith("DOOR_"); }

        boolean npc() {
            return switch (this) { case STAFF, BANKER, POLICE_DESK, LENNY, FENCE, SMUGGLER -> true; default -> false; };
        }
    }

    Location center(World w) { return new Location(w, x + 0.5, y + 0.5, z + 0.5, yaw, 0); }

    Location feet(World w) { return new Location(w, x + 0.5, y, z + 0.5, yaw, 0); }

    String write() { return type + ";" + data + ";" + x + ";" + y + ";" + z + ";" + yaw; }

    static Point read(String s) {
        String[] p = s.split(";", -1);
        return new Point(Type.valueOf(p[0]), p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                Float.parseFloat(p[5]));
    }
}
