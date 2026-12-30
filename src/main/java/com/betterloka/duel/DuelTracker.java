package com.betterloka.duel;

import com.betterloka.BetterLoka;
import com.betterloka.config.BetterLokaConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Loka Helper's duel statistics: when a duel ends, one line in chat that opens the player's own
 * numbers in it, the duel kept in the {@link DuelLog}.
 *
 * <p>Only the player's own: their hits, crits, sweeps, combo, pots and ping. The opponent's are not
 * read, counted, shown or sent — of them the mod keeps only the name.
 *
 * <p>A duel starts with Loka's {@code Match Ready! [Click to join]} line, whoever answers it, and ends
 * when the player dies, when the server says how it went, when the player is sent to another server
 * or world after fighting, or when nobody has struck for twenty seconds. Loka fights its duels on a
 * server of their own, so the summary is said once the player has arrived where they are sent
 * afterwards — see {@link DuelSession}. Nothing is sent to the server: joining the duel is the
 * player's own click on Loka's line.
 */
public final class DuelTracker {
    /** How far the sweep sound may be from the player and still be theirs: it is played where they stand. */
    private static final double SWEEP_RANGE = 1.5;
    /** A jump this far in one tick is a teleport, and after a fight, the end of it. Past a pearl's reach. */
    private static final double TELEPORT_BLOCKS = 128;

    /**
     * After a duel is said with no result: its result, read off the player's own ranked record on
     * Loka — the record from "Match Ready!" against the record now, a few times over eight minutes —
     * and meanwhile from whatever the server says.
     */
    private static final class ResultCheck {
        /** When to look at the record, after the summary: often at first, then less, for eight minutes. */
        static final long[] AFTER_MILLIS = {3_000, 8_000, 15_000, 30_000, 60_000, 120_000, 240_000, 480_000};
        /** How long the duel's screen says the result is being checked. */
        static final long SHOWN_MILLIS = 120_000;
        /** How long after the summary the server's word on the result is still read. */
        static final long TEXT_MILLIS = 25_000;

        final int entryId;
        final String opponent;
        final CompletableFuture<Map<String, int[]>> before;
        final long saidAt;
        int attempt;
        boolean inFlight;
        boolean done;

        ResultCheck(int entryId, String opponent, CompletableFuture<Map<String, int[]>> before, long saidAt) {
            this.entryId = entryId;
            this.opponent = opponent;
            this.before = before;
            this.saidAt = saidAt;
        }
    }

    /** Development only: count fights against any creature, so a dummy can stand in for a player. */
    public static boolean devAnyTarget;

    private static DuelTracker instance;

    private final BetterLokaConfig config;
    private final Supplier<DuelLog> log;
    private final Supplier<com.betterloka.api.LokaApi> loka;
    private final DuelSession session = new DuelSession();
    /** The player's ranked record as "Match Ready!" came, per ladder {wins, losses}; {@code null} if never asked. */
    private CompletableFuture<Map<String, int[]>> recordBefore;
    /** The latest duel said, while its result is still being found out. */
    private ResultCheck check;
    private final Map<Integer, String> names = new HashMap<>();
    private final Map<Integer, UUID> uuids = new HashMap<>();
    /** The player's own ping while a duel is on. */
    private PingTrace ping = new PingTrace();
    /** Splash potions the player just threw, waiting for their data: entity id → when. */
    private final Map<Integer, Long> thrown = new HashMap<>();
    /** Where the player was last tick: a different player or world is a move. */
    private net.minecraft.client.player.LocalPlayer seenPlayer;
    private ClientLevel seenLevel;
    private Vec3 lastPosition;

    /**
     * @param log where finished duels are kept; may give {@code null}
     */
    public DuelTracker(BetterLokaConfig config, Supplier<DuelLog> log,
                       Supplier<com.betterloka.api.LokaApi> loka) {
        this.config = config;
        this.log = log;
        this.loka = loka;
    }

    public void register() {
        instance = this;
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onMessage(message);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    // ---- the line that starts it ----

    /** Reads one line of chat: Loka's "Match Ready!", or how the duel went. */
    public void onMessage(Component message) {
        String line = message.getString();
        readOutcome(line, true);
        if (!DuelMessages.isMatchReady(line)) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        DuelBind.found(config);
        long now = System.currentTimeMillis();
        if (config.duelStats()) {
            // A new match: whatever came before it is said now, before its names are forgotten.
            say(client, session.arm(client.player.getId(), now));
            // The record before it, to tell the result by afterwards.
            recordBefore = ownRecord(client.player.getUUID());
            names.clear();
            uuids.clear();
            ping = new PingTrace();
        } else {
            session.forget();
        }
    }

    /** A title, subtitle or action bar: maybe how the duel went. */
    public static void onTitle(Component text) {
        DuelTracker tracker = instance;
        if (tracker != null && text != null) {
            tracker.readOutcome(text.getString(), false);
        }
    }

    // ---- what the server shows (from DuelPacketsMixin and DuelSwingMixin) ----

    public static void onAnimate(int entityId, int action) {
        DuelTracker tracker = instance;
        if (tracker == null || tracker.session.duel() == null) {
            return;
        }
        if (action == ClientboundAnimatePacket.CRITICAL_HIT) {
            tracker.session.duel().crit(entityId, System.currentTimeMillis());
        }
    }

    public static void onDamage(int victimId, int causeId, int directId) {
        DuelTracker tracker = instance;
        if (tracker == null || tracker.session.duel() == null || causeId < 0 || causeId != directId) {
            // Not melee: an arrow, a potion, a fall.
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }
        int self = client.player.getId();
        if (victimId != self && causeId != self) {
            // Between two others.
            return;
        }
        Entity victim = client.level.getEntity(victimId);
        Entity attacker = client.level.getEntity(causeId);
        if (!(victim instanceof LivingEntity hurt) || !(attacker instanceof LivingEntity hitter)
                || !counts(hurt) || !counts(hitter)) {
            return;
        }
        tracker.remember(causeId == self ? hurt : hitter);
        tracker.session.duel().hit(causeId, victimId, System.currentTimeMillis());
    }

    public static void onSound(Identifier sound, double x, double y, double z) {
        DuelTracker tracker = instance;
        if (tracker == null || tracker.session.duel() == null || !SoundEvents.PLAYER_ATTACK_SWEEP.location().equals(sound)) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }
        if (client.player.position().distanceTo(new Vec3(x, y, z)) <= SWEEP_RANGE) {
            tracker.session.duel().sweep(System.currentTimeMillis());
        }
    }

    /**
     * A splash potion the player threw has appeared: the spawn names its thrower. What it
     * is arrives with its data a moment later ({@link #onEntityData}); it is held until then.
     */
    public static void onSplashPotion(int entityId, int throwerId) {
        DuelTracker tracker = instance;
        if (tracker == null || tracker.session.duel() == null || Minecraft.getInstance().player == null
                || throwerId != Minecraft.getInstance().player.getId()) {
            return;
        }
        tracker.thrown.put(entityId, System.currentTimeMillis());
        onEntityData(entityId);
    }

    /** Something's data has arrived; for a potion just thrown, that says whether it is a heal. */
    public static void onEntityData(int entityId) {
        DuelTracker tracker = instance;
        if (tracker == null || tracker.thrown.isEmpty()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (!tracker.thrown.containsKey(entityId) || client.level == null) {
            return;
        }
        Entity entity = client.level.getEntity(entityId);
        if (!(entity instanceof net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion potion)) {
            return;
        }
        ItemStack item = potion.getItem();
        net.minecraft.world.item.alchemy.PotionContents contents = item.get(DataComponents.POTION_CONTENTS);
        if (contents == null || (contents.potion().isEmpty() && contents.customEffects().isEmpty())) {
            // Still the blank potion every thrown one starts as: what it is has not come yet.
            return;
        }
        tracker.thrown.remove(entityId);
        if (HealPots.isHealPot(item) && tracker.session.duel() != null) {
            tracker.session.duel().pot();
        }
    }

    /** A left click that swung the arm: at somebody or at the air, never at a block. */
    public static void onOwnSwing(HitResult hit) {
        DuelTracker tracker = instance;
        Minecraft client = Minecraft.getInstance();
        if (tracker == null || tracker.session.duel() == null || client.player == null
                || (hit != null && hit.getType() == HitResult.Type.BLOCK)
                || !holdsWeapon(client.player.getMainHandItem())) {
            return;
        }
        tracker.session.duel().swing();
    }

    private static boolean counts(LivingEntity entity) {
        return entity instanceof Player || devAnyTarget;
    }

    /** A sword, an axe, a mace, a trident, a spear: anything the game itself calls a weapon. */
    private static boolean holdsWeapon(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.has(DataComponents.WEAPON);
    }

    private void remember(Entity entity) {
        names.put(entity.getId(), entity.getName().getString());
        uuids.put(entity.getId(), entity.getUUID());
    }

    /**
     * Reads the player's own ping from the player list. The server refreshes it there about every
     * thirty seconds, so most ticks read the same value, and {@link PingTrace} keeps only a change.
     */
    private void samplePing(Minecraft client, long now) {
        ClientPacketListener connection = client.getConnection();
        PlayerInfo listed = connection == null ? null : connection.getPlayerInfo(client.player.getUUID());
        if (listed != null) {
            ping.sample(now, listed.getLatency());
        }
    }

    // ---- the clock ----

    private void tick(Minecraft client) {
        if (!thrown.isEmpty()) {
            // Whatever never said what it was in two seconds is let go.
            long now = System.currentTimeMillis();
            thrown.values().removeIf(held -> now - held > 2000);
        }
        long now = System.currentTimeMillis();
        var player = client.player;
        if (player != seenPlayer || client.level != seenLevel) {
            // Another server (with no player at all while the proxy switches), another world, or a
            // respawn: on the way to a duel, or the end of one.
            seenPlayer = player;
            seenLevel = client.level;
            moved(player == null ? null : player.getId(), now);
            lastPosition = player == null ? null : player.position();
        }
        if (player == null) {
            return;
        }
        Vec3 position = player.position();
        double jump = lastPosition == null ? 0 : position.distanceTo(lastPosition);
        if (jump > TELEPORT_BLOCKS) {
            moved(player.getId(), now);
        }
        lastPosition = position;
        if (session.duel() != null) {
            samplePing(client, now);
        }
        say(client, session.tick(player.getId(), player.isDeadOrDying(), now));
        checkResult(client, now);
    }

    private void moved(Integer self, long now) {
        if (session.duel() != null && !session.duel().fought()) {
            // On the way to the duel: the ping on the last server is not the one on this one.
            ping = new PingTrace();
        }
        session.moved(self, now);
    }

    /**
     * Keeps a finished duel in the duel log and says it in chat in one short line, which opens the
     * duel's screen — the player's own hits, crits, sweeps, combo, ping, season and ranks — when clicked.
     */
    private void say(Minecraft client, DuelStats.Summary summary) {
        if (summary == null || !config.duelStats() || client.player == null) {
            return;
        }
        String opponent = names.getOrDefault(summary.opponentId(), "?");
        UUID uuid = uuids.get(summary.opponentId());
        PingTrace.Summary own = ping.summary(summary.startedAt(), summary.endedAt());

        DuelLog duelLog = log == null ? null : log.get();
        DuelLog.Entry entry = duelLog == null ? null : duelLog.add(System.currentTimeMillis(),
                client.player.getName().getString(), client.player.getUUID(), opponent, uuid, summary, own);
        chat(client, summaryLine(summary, opponent, entry == null ? -1 : entry.id()));
        BetterLoka.LOGGER.info("[betterloka] duel vs {} said in chat (duel #{}, result {}, ping {})", opponent,
                entry == null ? "-" : entry.id(), summary.result(), own == null ? "none" : own.readings() + " readings");
        if (entry != null) {
            settle(check);
            check = new ResultCheck(entry.id(), opponent, recordBefore, System.currentTimeMillis());
            recordBefore = null;
            if (summary.result() != DuelStats.Result.UNKNOWN) {
                // Known already: nothing to wait for.
                settle(check);
            }
        }
    }

    // ---- the result, when nobody was seen to die ----

    /**
     * A title, the action bar or a line of chat while a duel is on or just over: maybe the server
     * saying how it went. Chat that starts with a player's name is a player talking, and is not read.
     */
    private void readOutcome(String text, boolean chat) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !config.duelStats()) {
            return;
        }
        long now = System.currentTimeMillis();
        DuelStats duel = session.duel();
        boolean fighting = duel != null && duel.fought();
        DuelStats.Summary pending = session.pending();
        boolean lately = check != null && now - check.saidAt < ResultCheck.TEXT_MILLIS;
        if (!fighting && pending == null && !lately) {
            return;
        }
        ClientPacketListener connection = client.getConnection();
        if (chat && DuelOutcome.looksLikePlayerChat(text, name -> connection != null && connection.getPlayerInfo(name) != null)) {
            return;
        }
        String opponent = fighting ? names.get(duel.opponent())
                : pending != null ? names.get(pending.opponentId()) : check.opponent;
        DuelStats.Result result = DuelOutcome.fromText(text, client.player.getName().getString(), opponent);
        if (result == null) {
            return;
        }
        BetterLoka.LOGGER.info("[betterloka] duel result {} read from \"{}\"", result, text);
        if (!session.decide(result, now) && lately && !check.done) {
            resolve(check.entryId, result, null, "text");
            settle(check);
        }
    }

    /** Asks for the player's ranked record now, per ladder {wins, losses}. */
    private CompletableFuture<Map<String, int[]>> ownRecord(UUID self) {
        com.betterloka.api.LokaApi api = loka == null ? null : loka.get();
        if (api == null || self == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("no Loka API"));
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                com.betterloka.api.model.LokaPlayer player = api.findPlayerByUuid(self);
                Map<String, int[]> record = new HashMap<>();
                if (player != null) {
                    player.ranked().forEach((ladder, ranked) ->
                            record.put(ladder.profileKey(), new int[]{ranked.wins(), ranked.losses()}));
                }
                return record;
            } catch (com.betterloka.api.ApiException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, api.executor());
    }

    /** Once a tick: the latest duel's record, when the next look at it is due. */
    private void checkResult(Minecraft client, long now) {
        ResultCheck current = check;
        if (current == null || current.done || current.inFlight || client.player == null) {
            return;
        }
        if (current.before == null || current.before.isCompletedExceptionally()) {
            settle(current);
            return;
        }
        if (!current.before.isDone() || now - current.saidAt < ResultCheck.AFTER_MILLIS[current.attempt]) {
            return;
        }
        current.inFlight = true;
        ownRecord(client.player.getUUID()).whenComplete((after, failure) -> client.execute(() -> {
            current.inFlight = false;
            if (current.done) {
                return;
            }
            DuelOutcome.Recorded recorded = failure == null ? DuelOutcome.fromRecords(current.before.join(), after) : null;
            if (recorded != null) {
                BetterLoka.LOGGER.info("[betterloka] duel #{} result {} on {} from the ranked record", current.entryId,
                        recorded.result(), recorded.ladder());
                resolve(current.entryId, recorded.result(), recorded.ladder(), "profile");
                settle(current);
            } else if (++current.attempt >= ResultCheck.AFTER_MILLIS.length) {
                settle(current);
            }
        }));
    }

    private void resolve(int entryId, DuelStats.Result result, String ladder, String by) {
        DuelLog duelLog = log == null ? null : log.get();
        if (duelLog != null) {
            duelLog.resolve(entryId, result, ladder, by);
        }
    }

    /** The check is over: the duel is as known as it will be. */
    private void settle(ResultCheck finished) {
        if (finished == null || finished.done) {
            return;
        }
        finished.done = true;
    }

    /** Whether duel {@code id}'s result is still being found out. */
    public static boolean checking(int id) {
        DuelTracker tracker = instance;
        ResultCheck current = tracker == null ? null : tracker.check;
        return current != null && current.entryId == id && !current.done
                && System.currentTimeMillis() - current.saidAt < ResultCheck.SHOWN_MILLIS;
    }

    /** The click that opens duel {@code id}'s screen; handled in the game, never sent anywhere. */
    public static ClickEvent openDuel(int id) {
        return new ClickEvent.Custom(Identifier.fromNamespaceAndPath("betterloka", "duel/" + id), Optional.empty());
    }

    /** {@code betterloka:duel/12} → 12, or -1 if the click is not one of these. */
    public static int duelId(Identifier id) {
        if (id == null || !"betterloka".equals(id.getNamespace()) || !id.getPath().startsWith("duel/")) {
            return -1;
        }
        try {
            return Integer.parseInt(id.getPath().substring("duel/".length()));
        } catch (NumberFormatException bad) {
            return -1;
        }
    }

    /** "Duel vs Knucior · 0:42 · Won", and under it the link to the whole of it. */
    static MutableComponent summaryLine(DuelStats.Summary summary, String opponent, int id) {
        MutableComponent text = Component.translatable("betterloka.duel.summary",
                Component.literal(opponent).withStyle(ChatFormatting.GOLD), clock(summary.millis()));
        if (summary.result() == DuelStats.Result.WON) {
            text.append(Component.literal(" · ")).append(Component.translatable("betterloka.duel.won")
                    .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
        } else if (summary.result() == DuelStats.Result.LOST) {
            text.append(Component.literal(" · ")).append(Component.translatable("betterloka.duel.lost")
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        }
        if (id <= 0) {
            return text;
        }
        text.append(Component.literal("\n ")).append(Component.translatable("betterloka.duel.open")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE));
        ClickEvent click = openDuel(id);
        return text.withStyle(style -> style.withClickEvent(click)
                .withHoverEvent(new HoverEvent.ShowText(Component.translatable("betterloka.duel.open_hover"))));
    }

    private static String clock(long millis) {
        long seconds = Math.round(millis / 1000.0);
        return seconds / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", seconds % 60);
    }

    /** A line in the player's own chat, with the mod's name in front. Nothing goes to the server. */
    private static void chat(Minecraft client, Component line) {
        if (client.player != null) {
            client.player.sendSystemMessage(Component.literal("[BetterLoka] ")
                    .withStyle(ChatFormatting.DARK_AQUA).append(line));
        }
    }

    // ---- for the dev harness ----

    public static DuelTracker get() {
        return instance;
    }

    public String devState() {
        DuelStats duel = session.duel();
        if (duel == null) {
            return session.waiting() ? "duel over, summary waiting" : "no duel";
        }
        DuelStats.Summary summary = duel.summary();
        return "you " + summary.you().hits() + "/" + summary.you().swings() + " crits " + summary.you().crits()
                + " sweeps " + summary.you().sweeps() + " pots " + summary.you().pots()
                + " | opponent " + summary.opponentId() + " fought " + duel.fought();
    }

    /** Development only: the duel's numbers, as the summary would give them. */
    public DuelStats.Summary devSummary() {
        return session.duel() == null ? null : session.duel().summary();
    }
}
