package pl.robrun;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/** Wszystko, co gra wie o graczu. Pola pod „chwilowe” giną przy wyjściu. */
final class Profile {
    final UUID id;
    String name = "?";
    Role role = Role.OUTLAW;
    double heat;
    int wanted;
    long bank, stash, salary, spent;
    /** Wartość ekwipunku przy wyjściu z gry, żeby rajd federalny policzył ją nieobecnym. */
    long carried;
    boolean bankOpen, bigBag, debtPaid, welcomed;
    /** Lata odsiadki = autorytet. Przechodzą przez każdy rajd federalny. */
    int years = 1;
    final Set<String> unlocked = new HashSet<>(), cars = new HashSet<>();
    String clan;
    int copDeaths;
    long jailUntil;
    /** Ekwipunek oddany do depozytu na czas służby. */
    byte[] deposit;
    List<ItemStack> trunk = List.of();
    int robberies, arrests, raids;
    /** Który rajd federalny już objął tego gracza. */
    long wipedId;
    /** Zapisane, gdy gracz wyszedł w trakcie walki albo obezwładniony. */
    boolean punishOnJoin;

    // --- chwilowe ---
    transient long orderUntil, cuffedUntil, downedUntil, combatUntil, backupUntil, backupCooldown, frozenUntil, sneakSince;
    transient UUID orderBy, cuffedBy, downedBy;
    transient boolean surrendered, sirenOrder, packLoaded, packSent;
    transient int downDamage;
    transient ItemStack cargo;
    transient org.bukkit.entity.ItemDisplay cargoEntity;

    Profile(UUID id) { this.id = id; }

    boolean downed() { return downedUntil > 0; }

    boolean cuffed() { return cuffedUntil > 0; }

    boolean jailed() { return jailUntil > System.currentTimeMillis(); }

    /** Nie może nic zrobić: leży, klęczy, w kajdankach albo czeka na powrót. */
    boolean helpless() { return downed() || cuffed() || surrendered || jailed() || frozenUntil > System.currentTimeMillis(); }

    int notoriety() { return role == Role.CRIMINAL ? Rules.notoriety(heat) : 0; }

    void clearCombat() {
        orderUntil = cuffedUntil = downedUntil = combatUntil = sneakSince = 0;
        orderBy = cuffedBy = downedBy = null;
        surrendered = sirenOrder = false;
        downDamage = 0;
    }

    void save(YamlConfiguration y) {
        y.set("name", name); y.set("role", role.name()); y.set("heat", heat); y.set("wanted", wanted);
        y.set("bank", bank); y.set("stash", stash); y.set("salary", salary); y.set("spent", spent); y.set("carried", carried);
        y.set("bankOpen", bankOpen); y.set("bigBag", bigBag); y.set("debtPaid", debtPaid); y.set("welcomed", welcomed);
        y.set("years", years); y.set("unlocked", List.copyOf(unlocked)); y.set("cars", List.copyOf(cars));
        y.set("clan", clan); y.set("copDeaths", copDeaths); y.set("jailUntil", jailUntil);
        y.set("deposit", deposit); y.set("trunk", trunk.isEmpty() ? null : ItemStack.serializeItemsAsBytes(trunk));
        y.set("robberies", robberies); y.set("arrests", arrests); y.set("raids", raids); y.set("punish", punishOnJoin); y.set("wiped", wipedId);
    }

    void load(YamlConfiguration y) {
        name = y.getString("name", name);
        role = Role.valueOf(y.getString("role", "OUTLAW"));
        heat = y.getDouble("heat"); wanted = y.getInt("wanted");
        bank = y.getLong("bank"); stash = y.getLong("stash"); salary = y.getLong("salary"); spent = y.getLong("spent"); carried = y.getLong("carried");
        bankOpen = y.getBoolean("bankOpen"); bigBag = y.getBoolean("bigBag"); debtPaid = y.getBoolean("debtPaid");
        welcomed = y.getBoolean("welcomed"); years = Math.max(1, y.getInt("years", 1));
        unlocked.addAll(y.getStringList("unlocked")); cars.addAll(y.getStringList("cars"));
        clan = y.getString("clan"); copDeaths = y.getInt("copDeaths"); jailUntil = y.getLong("jailUntil");
        deposit = (byte[]) y.get("deposit");
        if (y.get("trunk") instanceof byte[] b) trunk = List.of(ItemStack.deserializeItemsFromBytes(b));
        robberies = y.getInt("robberies"); arrests = y.getInt("arrests"); raids = y.getInt("raids");
        punishOnJoin = y.getBoolean("punish"); wipedId = y.getLong("wiped");
    }

    /** Rajd federalny zabiera wszystko poza autorytetem, nazwą i statystykami. */
    void wipe() {
        role = Role.OUTLAW;
        heat = 0; wanted = 0; bank = stash = salary = spent = carried = 0;
        bankOpen = bigBag = debtPaid = false;
        unlocked.clear(); cars.clear();
        clan = null; copDeaths = 0; jailUntil = 0; deposit = null; trunk = List.of(); punishOnJoin = false;
        clearCombat();
    }
}
