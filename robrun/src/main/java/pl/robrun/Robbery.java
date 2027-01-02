package pl.robrun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;

/** Napady na 28 celów: pracownicy, alarm, zamki, sejfy, skarbiec i powrót celu do stanu początkowego. */
final class Robbery {
    static final class State {
        final Targets.Target target;
        final Set<Point> used = new HashSet<>();
        final Map<Point, Long> drilling = new HashMap<>();
        final Map<Point, BlockData> changed = new HashMap<>();
        final Map<Point, Staff> staff = new HashMap<>();
        boolean alarmOff, alarmRaised, vaultOpen, goldOpen;
        long resetAt, bellUntil;
        State(Targets.Target t) { target = t; }
    }

    static final class Staff { double call, hp = 20; long scaredUntil; boolean called; TextDisplay label; }

    private final RobRunPlugin plugin;
    final Map<String, State> states = new HashMap<>();
    private final Map<UUID, Long> shots = new HashMap<>();
    private final List<String> withSafe = new ArrayList<>(), withRoom = new ArrayList<>(), withCard = new ArrayList<>();

    Robbery(RobRunPlugin plugin) {
        this.plugin = plugin;
        for (Targets.Target t : Targets.ALL.values()) {
            states.put(t.id(), new State(t));
            String all = String.join("", t.plan().rows());
            if (all.contains("s")) withSafe.add(t.id());
            if (all.contains("K")) withRoom.add(t.id());
            if (all.contains("X")) withCard.add(t.id());
        }
        plugin.timer(10, this::tick);
    }

    private static int rnd(int a, int b) { return ThreadLocalRandom.current().nextInt(a, b + 1); }

    private static boolean chance(double p) { return ThreadLocalRandom.current().nextDouble() < p; }

    private static <T> T pick(List<T> l) { return l.get(ThreadLocalRandom.current().nextInt(l.size())); }

    private double time(double s) { return s * plugin.getConfig().getDouble("robbery.time-multiplier", 1); }

    // ------------------------------------------------------------------ kliknięcie w punkt

    void interact(Player p, Point pt) {
        Profile pr = plugin.profile(p);
        State st = states.get(pt.data());
        if (st == null) return;
        if (pr.role == Role.POLICE) { police(p, pt, st); return; }
        if (pr.role != Role.CRIMINAL) {
            p.sendActionBar(Msg.mm("<red>Cywil nie kradnie. <gray>Załóż kominiarkę: <white>Shift + F"));
            return;
        }
        if (plugin.actions.busy(p)) return;
        if (pr.cargo != null) { p.sendActionBar(Msg.mm("<red>Masz zajęte ręce. Odłóż ładunek: <white>Shift + PPM")); return; }
        if (pt.type() == Point.Type.DOOR_VAULT && st.used.contains(pt) && !st.vaultOpen) { plugin.actions.start(p, "Otwierasz zapadkę awaryjną…", 8, () -> release(st, pt)); return; }
        if (st.used.contains(pt)) { p.sendActionBar(Msg.mm("<gray>Tu już nic nie ma.")); return; }
        if (!pt.type().door() && !reachable(p, pt)) return;
        switch (pt.type()) {
            case CABINET -> act(p, pt, "Przeszukujesz szafkę…", 2.5, 1, false, () -> cabinet(p, pt, st));
            case REGISTER -> act(p, pt, "Opróżniasz kasę…", 3, 2, true, () -> Items.addCash(p, rnd(500, 1400) * factor(st)));
            case SMALL_SAFE -> {
                if (!Items.hasKey(p, "safe_key", pt.data())) { need(p, "Klucz do sejfu — " + st.target.name()); return; }
                act(p, pt, "Otwierasz sejf kluczem…", 4, 6, false, () -> Items.takeKey(p, "safe_key", pt.data()), () -> {
                    Items.addCash(p, rnd(6_000, 17_000));
                    if (chance(0.5)) loot(p, st, chance(0.3));
                    if (chance(0.40)) dropKey(p, "room_key", withRoom);
                });
            }
            case BIG_SAFE -> bigSafe(p, pt, st);
            case ALARM -> {
                if (st.alarmOff) { p.sendActionBar(Msg.mm("<green>Alarm już wyłączony")); return; }
                act(p, pt, "Rozbrajasz alarm…", 4, 1, false, () -> {
                    st.alarmOff = true;
                    st.bellUntil = 0;
                    Msg.send(p, "<green>Alarm rozbrojony.</green> Kasy i gabloty już nie zawyją.");
                });
            }
            case COMPUTER -> {
                if (Items.count(p, "usb") == 0) { need(p, Items.def("usb").name()); return; }
                act(p, pt, "Zgrywasz dane…", 6, 3, false, () -> {
                    long v = Items.charge(p, "usb", 50);
                    Msg.send(p, v < 0 ? "Wszystkie pendrive'y są pełne." : "Pendrive: <yellow>" + v + "/100");
                });
            }
            case JEWEL -> act(p, pt, "Rozbijasz gablotę…", 6, 3, true, () -> {
                block(st, pt, 0, Material.AIR);
                plugin.world().playSound(pt.center(plugin.world()), Sound.BLOCK_GLASS_BREAK, 2, 1);
                if (chance(0.10 + 0.02 * pr.notoriety())) Items.give(p, Items.of("earrings"));
                else Items.give(p, Items.of(chance(0.5) ? "ring" : "watch", rnd(1, 2)));
            });
            case EXHIBIT -> {
                if (Items.count(p, "glass_cutter") == 0) { need(p, Items.def("glass_cutter").name()); return; }
                act(p, pt, "Wycinasz szybę…", 6, 5, true, () -> Items.take(p, "glass_cutter", 1), () -> {
                    block(st, pt, 0, Material.AIR);
                    loot(p, st, chance(0.30 + 0.04 * pr.notoriety()));
                });
            }
            case RACK -> act(p, pt, "Opróżniasz stojak…", 4, 4, true, () -> {
                boolean armory = pt.data().equals("police");
                if (chance(armory ? 0.8 : 0.35)) {
                    String id = armory ? "rc556" : pick(List.of("cb45", "mc10", "dp9", "harris500", "jp7", "kl545"));
                    Items.give(p, Weapons.item(id, armory ? 3 : chance(0.2) ? 2 : 1));
                }
                String ammo = pick(List.of("ammo_pistol", "ammo_rifle", "ammo_shotgun"));
                Items.give(p, Items.of(ammo, rnd(20, 48)));
                if (armory && chance(0.5)) Items.give(p, Items.of(pick(List.of("badge_sgt", "badge_lt", "badge_cpt"))));
            });
            case EVIDENCE -> {
                if (Items.count(p, "lockpick") == 0) { need(p, Items.def("lockpick").name()); return; }
                act(p, pt, "Włamujesz się do dowodów…", 5, 3, false, () -> Items.give(p, Items.of("evidence", rnd(1, 3))));
            }
            case DEPOSIT -> {
                if (Items.count(p, "deposit_keys") == 0) { need(p, Items.def("deposit_keys").name()); return; }
                act(p, pt, "Otwierasz skrytkę…", 4, 3, false, () -> {
                    long v = Items.charge(p, "deposit_keys", 1);
                    Items.addCash(p, rnd(1_500, 4_000));
                    if (chance(0.25)) loot(p, st, chance(0.2));
                    if (v > 0) p.sendActionBar(Msg.mm("<yellow>Klucze do skrytek: " + v + "/60"));
                });
            }
            case CASH_PALLET -> act(p, pt, "Pakujesz banknoty…", 5, 8, true, () -> {
                block(st, pt, 0, Material.AIR);
                Items.addCash(p, rnd(14_000, 26_000));
            });
            case GOLD -> act(p, pt, "Zgarniasz złoto…", 6, 10, true, () -> {
                block(st, pt, 0, Material.AIR);
                Items.give(p, Items.of("gold_bar"));
            });
            case CARGO -> act(p, pt, "Podnosisz ładunek…", 3, 3, false, () -> {
                block(st, pt, 0, Material.AIR);
                plugin.cargo.carry(p, Items.of(chance(0.25) ? "reagent" : "crate"));
            });
            case DOOR_LOCK -> {
                if (Items.count(p, "lockpick") == 0) { need(p, Items.def("lockpick").name()); return; }
                act(p, pt, "Otwierasz zamek wytrychem…", 2.5, 1, false, () -> {
                    if (chance(0.25)) { Items.take(p, "lockpick", 1); p.sendActionBar(Msg.mm("<gray>Wytrych się złamał")); }
                    openDoor(st, pt);
                });
            }
            case DOOR_ROOM -> keyDoor(p, pt, st, "room_key");
            case DOOR_CARD -> keyDoor(p, pt, st, "keycard");
            case DOOR_ID -> keyDoor(p, pt, st, "id_card");
            case DOOR_VAULT -> vault(p, pt, st);
            default -> {}
        }
    }

    private boolean reachable(Player p, Point pt) {
        return p.getEyeLocation().distance(pt.center(plugin.world())) < 5;
    }

    private void need(Player p, String what) {
        p.sendActionBar(Msg.mm("<red>Potrzebujesz: <white>" + what));
        p.playSound(p, Sound.BLOCK_CHEST_LOCKED, 0.8f, 1);
    }

    private static long factor(State st) {
        return switch (st.target.size()) { case SMALL, HOUSE -> 1; case MEDIUM -> 2; case LARGE -> 4; };
    }

    /** Wspólna ścieżka czynności: po pasku postępu zużywa punkt, nalicza rozgłos, alarm i kamerę. */
    private void act(Player p, Point pt, String label, double seconds, double heat, boolean alarmed, Runnable done) {
        act(p, pt, label, seconds, heat, alarmed, () -> true, done);
    }

    /** cost zabiera klucz lub narzędzie dopiero na końcu, więc przerwana czynność nic nie kosztuje. */
    private void act(Player p, Point pt, String label, double seconds, double heat, boolean alarmed, BooleanSupplier cost, Runnable done) {
        State st = states.get(pt.data());
        touch(st);
        if (alarmed && !st.alarmOff) raise(st, p, "Alarm: " + st.target.name());
        plugin.actions.start(p, label, time(seconds), () -> {
            if (st.used.contains(pt)) { p.sendActionBar(Msg.mm("<red>Ktoś był szybszy.")); return; }
            if (!cost.getAsBoolean()) return;
            st.used.add(pt);
            done.run();
            crime(p, heat);
        });
    }

    private void crime(Player p, double heat) {
        Profile pr = plugin.profile(p);
        plugin.law.addHeat(p, heat);
        pr.robberies++;
        if (pr.notoriety() >= 2) Items.charge(p, "camera_u", 4);
        if (pr.notoriety() >= 4) Items.charge(p, "camera_e", 4);
    }

    // ------------------------------------------------------------------ łup

    private void loot(Player p, State st, boolean rare) {
        String id = pick(rare ? st.target.rare() : st.target.common());
        Items.give(p, Items.of(id));
        Items.Def d = Items.def(id);
        p.sendActionBar(Msg.mm(d.rarity().color + d.name() + " <gray>(" + Msg.money(d.value()) + ")"));
        if (d.rarity() == Items.Rarity.LEGENDARY) p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.4f);
    }

    private void dropKey(Player p, String id, List<String> targets) {
        if (targets.isEmpty()) return;
        String t = pick(targets);
        Items.give(p, Items.key(id, t));
        Msg.send(p, "Znajdujesz: " + Items.def(id).rarity().color + Items.def(id).name() + "<reset> <gray>— " + Targets.get(t).name());
    }

    private void cabinet(Player p, Point pt, State st) {
        int level = plugin.profile(p).notoriety();
        int n = 1 + (chance(0.25 + 0.08 * level) ? 1 : 0);
        for (int i = 0; i < n; i++) loot(p, st, chance(0.025 + 0.005 * level));
        if (chance(0.35)) Items.addCash(p, rnd(150, 900) * factor(st));
        if (chance(0.16)) dropKey(p, "safe_key", withSafe);
        else if (chance(0.05)) dropKey(p, "room_key", withRoom);
        if (chance(0.06)) Items.give(p, Items.of(pick(List.of("lockpick", "medkit", "smoke", "glass_cutter"))));
        if (chance(0.05)) Items.give(p, Items.of("fuse_u", rnd(1, 2)));
        if (chance(0.01)) Items.give(p, Items.of("yacht_key"));
        if (pt.data().equals("police") && chance(0.2)) Items.give(p, Items.of(chance(0.7) ? "badge_sgt" : "badge_lt"));
    }

    private void bigSafe(Player p, Point pt, State st) {
        Long until = st.drilling.get(pt);
        long now = System.currentTimeMillis();
        if (until == null) {
            if (!Items.take(p, "mini_drill", 1)) { need(p, Items.def("mini_drill").name()); return; }
            touch(st);
            long ms = (long) (time(60) * 1000);
            st.drilling.put(pt, now + ms);
            if (!st.alarmOff) raise(st, p, "Wiercenie sejfu: " + st.target.name());
            Msg.send(p, "Mini wiertło pracuje. Wróć do sejfu za <yellow>" + Msg.time(ms / 1000) + "</yellow>.");
        } else if (until > now) {
            p.sendActionBar(Msg.mm("<yellow>Wiercenie… jeszcze " + Msg.time((until - now) / 1000 + 1)));
        } else act(p, pt, "Opróżniasz sejf…", 3, 10, false, () -> {
            st.drilling.remove(pt);
            Items.addCash(p, rnd(8_000, 20_000));
            int dec = rnd(0, 2) + (chance(0.3) ? 1 : 0);
            for (int i = 0; i < dec; i++) Items.give(p, Items.of(chance(0.04) ? "decoder_l" : chance(0.25) ? "decoder_e" : "decoder_u"));
            if (chance(0.5)) loot(p, st, chance(0.4));
            if (chance(0.25)) Items.give(p, Items.of(chance(0.1) ? "fuse_l" : "fuse_e"));
            if (chance(0.18)) dropKey(p, "keycard", withCard);
        });
    }

    // ------------------------------------------------------------------ drzwi

    private void keyDoor(Player p, Point pt, State st, String key) {
        if (!Items.hasKey(p, key, pt.data())) { need(p, Items.def(key).name() + " — " + st.target.name()); return; }
        act(p, pt, "Otwierasz drzwi…", 1.5, 3, false, () -> Items.takeKey(p, key, pt.data()), () -> {
            openDoor(st, pt);
            if (pt.type() == Point.Type.DOOR_ID && pt.data().equals("bank")) {
                st.goldOpen = true;
                for (Player o : plugin.players()) Msg.title(o, "<gold>UWAGA!", "<yellow>Złoty skarbiec otwarty!", 3);
            }
        });
    }

    private void vault(Player p, Point pt, State st) {
        Long until = st.drilling.get(pt);
        long now = System.currentTimeMillis();
        if (until != null) {
            p.sendActionBar(Msg.mm("<yellow>Wiercenie skarbca… jeszcze " + Msg.time(Math.max(0, until - now) / 1000 + 1)));
            return;
        }
        if (!Items.take(p, "drill", 1)) { need(p, Items.def("drill").name() + " (Podejrzane drzwi u Lenny'ego)"); return; }
        touch(st);
        long ms = (long) (time(120) * 1000);
        st.drilling.put(pt, now + ms);
        raise(st, p, "NAPAD NA BANK");
        for (Player o : plugin.players()) {
            Msg.title(o, "<red>NAPAD NA BANK!", "<gray>Ktoś wierci w skarbcu Looty Bay", 3);
            o.playSound(o, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.5f, 1.4f);
        }
        plugin.law.addHeat(p, 20);
    }

    /** Zamknięty przez policję skarbiec otwiera się bez wiertła, ale drugiej nagrody za zamknięcie nie ma. */
    private void release(State st, Point pt) {
        if (st.vaultOpen || !st.used.contains(pt)) return;
        openDoor(st, pt);
        st.vaultOpen = false;
    }

    private void openDoor(State st, Point pt) {
        World w = plugin.world();
        if (pt.type() == Point.Type.DOOR_VAULT) {
            for (int i = 0; i < 3; i++) block(st, new Point(pt.type(), pt.data(), pt.x(), pt.y() + i, pt.z(), 0), 0, Material.AIR);
            st.vaultOpen = true;
            w.playSound(pt.center(w), Sound.BLOCK_IRON_DOOR_OPEN, SoundCategory.BLOCKS, 3, 0.5f);
            return;
        }
        setOpen(pt, true);
        w.playSound(pt.center(w), Sound.BLOCK_IRON_DOOR_OPEN, 1, 1);
    }

    private void setOpen(Point pt, boolean open) {
        Block b = plugin.world().getBlockAt(pt.x(), pt.y(), pt.z());
        if (b.getBlockData() instanceof Door d) { d.setOpen(open); b.setBlockData(d, false); }
        Block u = b.getRelative(0, 1, 0);
        if (u.getBlockData() instanceof Door d) { d.setOpen(open); u.setBlockData(d, false); }
    }

    private void block(State st, Point pt, int dy, Material m) {
        Block b = plugin.world().getBlockAt(pt.x(), pt.y() + dy, pt.z());
        st.changed.putIfAbsent(pt, b.getBlockData());
        b.setType(m, false);
    }

    // ------------------------------------------------------------------ alarm i pracownicy

    private void raise(State st, Player p, String what) {
        if (st.alarmRaised) return;
        st.alarmRaised = true;
        st.bellUntil = System.currentTimeMillis() + 45_000;
        plugin.police.report(p.getLocation(), what, p);
        for (Player m : plugin.groups.party(p)) m.sendActionBar(Msg.mm("<red>ALARM! Policja dostała zgłoszenie"));
    }

    void gunshot(Player p) {
        if (plugin.zone(p) != Layout.Zone.CITY || plugin.profile(p).role != Role.CRIMINAL) return;
        long now = System.currentTimeMillis();
        if (shots.getOrDefault(p.getUniqueId(), 0L) > now) return;
        shots.put(p.getUniqueId(), now + 30_000);
        plugin.police.report(p.getLocation(), "Strzały na ulicy", p);
    }

    void hurtStaff(Player p, Entity npc, double dmg) {
        Point pt = plugin.npcs.byEntity.get(npc.getUniqueId());
        if (pt == null || pt.type() != Point.Type.STAFF || plugin.profile(p).role != Role.CRIMINAL) return;
        State st = states.get(pt.data());
        Staff s = st.staff.computeIfAbsent(pt, k -> new Staff());
        if (s.hp == 20) plugin.law.addWanted(p, 1, "Atakujesz pracownika");
        s.hp -= dmg;
        s.scaredUntil = System.currentTimeMillis() + 20_000;
        ((Mannequin) npc).playHurtAnimation(0);
        npc.getWorld().playSound(npc.getLocation(), Sound.ENTITY_PLAYER_HURT, 1, 1);
        touch(st);
        if (s.hp <= 0) {
            npc.getWorld().spawnParticle(Particle.POOF, npc.getLocation().add(0, 1, 0), 15, 0.3, 0.5, 0.3, 0.02);
            if (s.label != null) s.label.remove();
            plugin.npcs.hide(pt);
            plugin.law.addWanted(p, 1, "Zabijasz pracownika");
        }
    }

    private void touch(State st) {
        if (st.resetAt == 0) {
            int min = switch (st.target.size()) { case SMALL, HOUSE -> 5; case MEDIUM -> 8; case LARGE -> 15; };
            st.resetAt = System.currentTimeMillis() + (long) (min * 60_000 * plugin.getConfig().getDouble("robbery.respawn-multiplier", 1));
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        World w = plugin.world();
        List<Player> criminals = plugin.players().stream()
                .filter(p -> plugin.profile(p).role == Role.CRIMINAL && !plugin.profile(p).helpless()).toList();
        // pracownicy: widzą kominiarkę → dzwonią; broń wycelowana w nich to powstrzymuje
        if (!criminals.isEmpty())
            for (var e : List.copyOf(plugin.npcs.byPoint.entrySet())) {
                Point pt = e.getKey();
                if (pt.type() != Point.Type.STAFF) continue;
                Mannequin npc = e.getValue();
                State st = states.get(pt.data());
                Player seen = null;
                for (Player c : criminals) {
                    double d = c.getLocation().distance(npc.getLocation());
                    if (d > 14 || !c.hasLineOfSight(npc)) continue;
                    if (seen == null || d < seen.getLocation().distance(npc.getLocation())) seen = c;
                }
                if (seen == null) continue;
                Staff s = st.staff.computeIfAbsent(pt, k -> new Staff());
                for (Player c : criminals)
                    if (c.getLocation().distance(npc.getLocation()) < 12 && c.hasLineOfSight(npc)
                            && Weapons.aimsAt(c, npc.getEyeLocation().subtract(0, 0.5, 0), 12)) s.scaredUntil = now + 12_000;
                touch(st);
                Location face = npc.getLocation();
                face.setDirection(seen.getLocation().subtract(npc.getLocation()).toVector());
                npc.setRotation(face.getYaw(), 0);
                boolean scared = s.scaredUntil > now;
                npc.setPose(scared ? Pose.SNEAKING : Pose.STANDING);
                if (s.label == null || !s.label.isValid())
                    s.label = plugin.npcs.text(npc.getLocation().add(0, 2.1, 0), "", 0.8f);
                if (s.called) s.label.text(Msg.mm("<red>☎ Policja już jedzie!"));
                else if (scared) s.label.text(Msg.mm("<yellow>Nie strzelaj!"));
                else {
                    s.call += 0.5;
                    int full = plugin.getConfig().getInt("robbery.staff-call-seconds", 10);
                    s.label.text(Msg.mm("<red>☎ Dzwoni… " + "|".repeat((int) Math.min(10, s.call * 10 / full))
                            + "<dark_gray>" + "|".repeat((int) Math.max(0, 10 - s.call * 10 / full))));
                    if (s.call >= full) { s.called = true; raise(st, seen, "Napad: " + st.target.name()); }
                }
            }
        for (State st : states.values()) {
            if (st.resetAt == 0) continue;
            List<Point> pts = null;
            if (st.bellUntil > now && plugin.getServer().getCurrentTick() % 20 < 10) {
                pts = plugin.points.target(st.target.id());
                if (!pts.isEmpty()) w.playSound(pts.getFirst().center(w), Sound.BLOCK_BELL_USE, SoundCategory.BLOCKS, 3f, 1.9f);
            }
            for (var d : List.copyOf(st.drilling.entrySet())) {
                Location l = d.getKey().center(w);
                if (d.getValue() > now) {
                    w.spawnParticle(Particle.ELECTRIC_SPARK, l.clone().add(0, 0.3, 0), 10, 0.5, 0.4, 0.5, 0.05);
                    w.playSound(l, Sound.BLOCK_GRINDSTONE_USE, SoundCategory.BLOCKS, d.getKey().type().door() ? 2.5f : 1f, 0.6f);
                } else if (d.getKey().type() == Point.Type.DOOR_VAULT) {
                    st.drilling.remove(d.getKey());
                    st.used.add(d.getKey());
                    openDoor(st, d.getKey());
                } else w.spawnParticle(Particle.HAPPY_VILLAGER, l, 2, 0.5, 0.5, 0.5);
            }
            if (st.resetAt < now) {
                if (pts == null) pts = plugin.points.target(st.target.id());
                if (pts.isEmpty()) { st.resetAt = 0; continue; }
                Location c = pts.getFirst().center(w);
                if (criminals.stream().anyMatch(p -> p.getLocation().distance(c) < 24)) { st.resetAt = now + 20_000; continue; }
                reset(st);
            }
        }
    }

    void reset(State st) {
        World w = plugin.world();
        st.changed.forEach((pt, data) -> w.getBlockAt(pt.x(), pt.y(), pt.z()).setBlockData(data, false));
        st.changed.clear();
        for (Point pt : plugin.points.target(st.target.id())) {
            if (pt.type().door() && pt.type() != Point.Type.DOOR_VAULT) setOpen(pt, false);
            if (pt.type() == Point.Type.STAFF && !plugin.npcs.byPoint.containsKey(pt)) plugin.npcs.npc(pt);
        }
        st.staff.values().forEach(s -> { if (s.label != null) s.label.remove(); });
        st.staff.clear();
        st.used.clear();
        st.drilling.clear();
        st.alarmOff = st.alarmRaised = st.vaultOpen = st.goldOpen = false;
        st.resetAt = st.bellUntil = 0;
    }

    void resetAll() { states.values().forEach(s -> { if (s.resetAt != 0 || !s.changed.isEmpty()) reset(s); }); }

    private void police(Player p, Point pt, State st) {
        if (pt.type() == Point.Type.DOOR_LOCK) { setOpen(pt, true); return; }
        if (pt.type() == Point.Type.ALARM && st.bellUntil > 0) { st.bellUntil = 0; p.sendActionBar(Msg.mm("<green>Alarm wyciszony")); }
        if (!pt.type().door() && pt.type() != Point.Type.CASH_PALLET) return;
        if (st.vaultOpen) secureVault(p, st);
    }

    /** Policjant kuca przy otwartym skarbcu i zamyka go. */
    void secureVault(Player p, State st) {
        if (!st.vaultOpen) return;
        plugin.actions.start(p, "Zamykasz skarbiec…", 5, () -> {
            if (!st.vaultOpen) return;
            st.vaultOpen = false;
            st.changed.entrySet().removeIf(e -> {
                if (e.getKey().type() != Point.Type.DOOR_VAULT) return false;
                plugin.world().getBlockAt(e.getKey().x(), e.getKey().y(), e.getKey().z()).setBlockData(e.getValue(), false);
                return true;
            });
            plugin.police.vaultSecured(p, p.getLocation());
        });
    }

    /** Otwarte drzwi skarbca to powietrze, więc policjant klika podłogę albo ścianę obok. */
    State openVaultNear(Location l) {
        for (State st : states.values()) {
            if (!st.vaultOpen) continue;
            for (Point pt : plugin.points.target(st.target.id()))
                if (pt.type() == Point.Type.DOOR_VAULT && pt.center(plugin.world()).distance(l) < 4) return st;
        }
        return null;
    }

}
