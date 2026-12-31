package com.betterloka.gui;

import com.betterloka.BetterLokaClient;
import com.betterloka.api.model.LokaPlayer;
import com.betterloka.api.model.ScheduledFight;
import com.betterloka.api.model.Territory;
import com.betterloka.conquest.Simulation;
import com.betterloka.conquest.Standings;
import com.betterloka.conquest.StandingsService;
import com.betterloka.conquest.StrengthMath;
import com.betterloka.fights.FightTiming;
import com.betterloka.fights.FightWatch;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Loka Calculator: what a conquest fight is worth in Strength.
 *
 * <p>Read from top to bottom, in three numbered steps. One, the player's town, looked up from their
 * own name the first time. Two, whom they fight: anybody in the ranking, a fight already declared,
 * several fights in a row, or two numbers typed by hand. Three, along the bottom and always in view,
 * the answer: a green tile with what a win gives and a red one with what a loss costs.
 *
 * <p>The arithmetic is {@link StrengthMath}; who stands where is {@link Standings}, read afresh
 * while the screen is open.
 */
public class LokaCalculatorScreen extends Screen implements LokaStyled {
    private static final int MAX_WIDTH = 520;

    private static final int LINE = 10;
    private static final int PAD = 6;
    private static final int GAP = 5;
    private static final int BOX_WIDTH = 60;
    private static final int STEP = 14;
    private static final int TAB_H = 18;
    private static final int RESULT_H = 58;
    private static final int ROW_H = 17;
    private static final int CARD_H = 34;

    private static final int YOU = 0xFF4FC3F7;
    private static final int THEM = 0xFFFF6B6B;

    /** The ways to say whom the fight is against. */
    private enum View {
        RIVALS("rivals", Items.IRON_SWORD),
        DECLARED("declared", Items.CLOCK),
        SERIES("series", Items.REPEATER),
        MANUAL("manual", Items.WRITABLE_BOOK);

        private final String key;
        private final Item icon;

        View(String key, Item icon) {
            this.key = "betterloka.calculator.view_" + key;
            this.icon = icon;
        }
    }

    private record Hit(int x, int y, int width, int height, Runnable action) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    /**
     * The fight whose worth stands along the bottom.
     *
     * @param world     where it is fought; {@code null} for numbers typed by hand
     * @param winPlace  {@code #2 → #1}, or {@code null} when there is no ranking to stand in
     */
    private record Duel(String world, String you, double yours, String them, double theirs, int k, int win, int lose,
                        boolean blocked, String winPlace, String losePlace) {
    }

    // Kept between openings, as the answer to "which town" does not change in a session.
    private static String query;
    private static boolean balak;
    private static View view = View.RIVALS;
    /** The fights being simulated, and for which side on which world; kept between openings. */
    private static final List<Simulation.Fight> simulated = new ArrayList<>();
    private static String simulatedFor;
    private static boolean lookedUpOwnTown;
    private static LokaCalculatorScreen devInstance;

    private final Screen parent;
    private final LokaWindow window;
    private final ScrollPanel scroll = new ScrollPanel();
    /** What can be clicked in the list, and what stands around it. */
    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> fixedHits = new ArrayList<>();

    private EditBox townField;
    private EditBox youField;
    private EditBox themField;
    private EditBox levelField;
    private String manualYou = "";
    private String manualThem = "";
    private String manualLevel = "";

    private Standings seen;
    private String seenQuery;
    private Standings.Match match;
    /** What the three boxes were last filled in for, so typing in them is not written over. */
    private String filledFor;
    /** What the boxes were last worked out from; nothing is recomputed until one of these is replaced. */
    private Standings filledStandings;
    private List<ScheduledFight> filledFights;
    private String pickedId;
    /** The declared fight that was clicked. */
    private String pickedFight;
    /** The simulation as last played out, and what it was played from. */
    private Simulation.Result simResult;
    private Standings simStandings;
    private String simKey;
    private boolean lookingUp;
    private int mouseX;
    private int mouseY;
    /** What to say by the pointer once everything else is drawn. */
    private Component tip;

    public LokaCalculatorScreen(Screen parent) {
        super(Component.translatable("betterloka.module.loka_calculator"));
        this.parent = parent;
        this.window = new LokaWindow(this.title, Component.translatable("betterloka.module.loka_calculator.desc"),
                this::onClose).content(MAX_WIDTH, Integer.MAX_VALUE);
    }

    private int contentWidth() {
        return window.innerWidth();
    }

    private int left() {
        return window.left();
    }

    private int tabsY() {
        return window.top() + 18 + GAP;
    }

    private int listTop() {
        return tabsY() + TAB_H + GAP + 1;
    }

    /** The answer sits along the bottom of the window whatever is above it. */
    private int resultY() {
        return window.bottom() - RESULT_H;
    }

    private int listBottom() {
        return resultY() - GAP - 1;
    }

    @Override
    protected void init() {
        window.layout(this.width, this.height);
        window.reserveHeader(CalculatorTabs.totalWidth(this.font) + 8);
        devInstance = this;
        if (query == null) {
            query = BetterLokaClient.config().calculatorTown();
        }
        int left = left();
        int width = contentWidth();

        Component label = Component.translatable("betterloka.calculator.town");
        int fieldX = left + STEP + 5 + this.font.width(label) + 6;
        int fieldWidth = Math.max(60, Math.min(130, left + width - worldsWidth() - 6 - fieldX));
        townField = new EditBox(this.font, fieldX, window.top(), fieldWidth, 18, label);
        townField.setMaxLength(48);
        townField.setHint(Component.translatable("betterloka.calculator.town_hint").withStyle(ChatFormatting.DARK_GRAY));
        townField.setValue(query);
        townField.setResponder(value -> query = value.strip());
        addRenderableWidget(townField);
        if (query.isBlank()) {
            setInitialFocus(townField);
        }

        youField = null;
        themField = null;
        levelField = null;
        if (view == View.MANUAL) {
            // Balak counts every fight the same, whatever the towns' levels.
            int boxes = balak ? 2 : 3;
            int y = manualY();
            youField = numberBox(manualX(0, boxes), y, manualYou, BOX_LABELS[0], value -> manualYou = value);
            themField = numberBox(manualX(1, boxes), y, manualThem, BOX_LABELS[1], value -> manualThem = value);
            levelField = balak ? null : numberBox(manualX(2, boxes), y, manualLevel, BOX_LABELS[2], value -> manualLevel = value);
        }

        scroll.setViewport(left, listTop(), width, listBottom() - listTop());

        if (query.isBlank() && !lookedUpOwnTown) {
            lookUpOwnTown();
        }
    }

    private static final String[] BOX_LABELS = {"betterloka.calculator.your_strength",
            "betterloka.calculator.their_strength", "betterloka.calculator.lowest_level"};

    private int manualY() {
        return listTop() + Math.max(LINE + 4, (listBottom() - listTop() - 18) / 2 + 2);
    }

    /** Where one of the boxes goes: each in the middle of its share of the width. */
    private int manualX(int index, int boxes) {
        int share = contentWidth() / boxes;
        return left() + share * index + (share - BOX_WIDTH) / 2;
    }

    private EditBox numberBox(int x, int y, String value, String labelKey, java.util.function.Consumer<String> onChange) {
        EditBox box = new EditBox(this.font, x, y, BOX_WIDTH, 18, Component.translatable(labelKey));
        box.setMaxLength(6);
        box.setValue(value);
        box.setResponder(onChange);
        addRenderableWidget(box);
        return box;
    }

    /** The first time, with nothing typed: the player's own town, from their own name. */
    private void lookUpOwnTown() {
        lookedUpOwnTown = true;
        lookingUp = true;
        String name = Minecraft.getInstance().getUser().getName();
        BetterLokaClient.lokaExecutor().execute(() -> {
            String town = null;
            try {
                LokaPlayer player = BetterLokaClient.lokaApi().findPlayerByName(name);
                if (player != null) {
                    // The name on the player's own record is often missing; the town roster is the sure way.
                    com.betterloka.api.model.LokaTown home = BetterLokaClient.lokaApi().findTownByMember(player.identityId());
                    town = home != null ? home.name() : player.inlineTownName();
                }
            } catch (Exception e) {
                // Not on Loka, or Loka cannot be reached: the box simply stays empty.
            }
            String found = town;
            Minecraft.getInstance().execute(() -> {
                lookingUp = false;
                if (found != null && !found.isBlank() && query.isBlank()) {
                    query = found;
                    BetterLokaClient.config().setCalculatorTown(found);
                    if (townField != null) {
                        townField.setValue(found);
                    }
                }
            });
        });
    }

    // ---- what the screen is about ----

    private void resolve(Standings standings) {
        if (standings == seen && query.equals(seenQuery)) {
            return;
        }
        seen = standings;
        seenQuery = query;
        Standings.Match found = standings.find(query);
        if (found == null || match == null || !found.side().id().equals(match.side().id())) {
            pickedId = null;
            scroll.reset();
        }
        match = found;
        if (match != null) {
            // A town in no alliance carries its own Strength, which the saved roster may have hours old.
            BetterLokaClient.standings().watch(match.town() != null ? match.town().id() : match.side().id());
            BetterLokaClient.config().setCalculatorTown(query);
        }
    }

    /** The world whose Strength is being counted: the side's own continent, or Balak. */
    private String world() {
        return balak ? "bigboi" : match == null ? null : match.side().world();
    }

    private static boolean isSide(Standings.Side side, String allianceId, String townId) {
        return side != null && ((side.alliance() && side.id().equals(allianceId)) || side.has(townId));
    }

    /** The fights on the books that this side is in, either way round. */
    private List<ScheduledFight> fightsOf(Standings.Side side) {
        List<ScheduledFight> mine = new ArrayList<>();
        for (ScheduledFight fight : BetterLokaClient.fights().fights()) {
            if (isSide(side, fight.attackerAllianceId(), fight.attackerTownId())
                    || isSide(side, fight.defenderAllianceId(), fight.defenderTownId())) {
                mine.add(fight);
            }
        }
        return mine;
    }

    private int kAgainst(Standings standings, Standings.Side other) {
        return standings.kFactor(world(), match.side(), match.town(), other, null);
    }

    /** Fills the three boxes for a new side, a new world or a row picked from the table. */
    private void fillManual(Standings standings) {
        if (match == null) {
            return;
        }
        List<ScheduledFight> fights = BetterLokaClient.fights().fights();
        if (filledFor != null && standings == filledStandings && fights == filledFights) {
            return;
        }
        filledStandings = standings;
        filledFights = fights;
        String world = world();
        Standings.Side you = match.side();
        Standings.Side them = null;
        if (pickedId != null) {
            for (Standings.Row row : standings.ranking(world, you)) {
                if (row.side().id().equals(pickedId)) {
                    them = row.side();
                }
            }
        }
        if (them == null) {
            for (ScheduledFight fight : fightsOf(you)) {
                Standings.Forecast forecast = standings.forecast(fight);
                if (forecast != null && StrengthMath.isBalak(fight.world()) == balak) {
                    them = isSide(you, fight.attackerAllianceId(), fight.attackerTownId()) ? forecast.defender() : forecast.attacker();
                    break;
                }
            }
        }
        if (them == null) {
            for (Standings.Row row : standings.ranking(world, you)) {
                if (!row.side().id().equals(you.id())) {
                    them = row.side();
                    break;
                }
            }
        }
        String key = you.id() + "|" + world + "|" + (them == null ? "" : them.id()) + "|" + you.strengthOn(world)
                + "|" + (them == null ? "" : them.strengthOn(world));
        if (key.equals(filledFor)) {
            return;
        }
        filledFor = key;
        double level = match.town() != null ? match.town().townLevel() : you.level();
        if (them != null) {
            level = Math.min(level, them.level());
        }
        manualYou = number(you.strengthOn(world));
        manualThem = them == null ? "" : number(them.strengthOn(world));
        manualLevel = number(Math.min(StrengthMath.MAX_TOWN_LEVEL, Math.floor(level)));
        set(youField, manualYou);
        set(themField, manualThem);
        set(levelField, manualLevel);
    }

    private static void set(EditBox box, String value) {
        if (box != null && !box.getValue().equals(value)) {
            box.setValue(value);
        }
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }

    /** {@code +14}, {@code -11}, and a plain {@code 0} for nothing either way. */
    private static String gain(int points) {
        return points == 0 ? "0" : "+" + points;
    }

    private static String loss(int points) {
        return points == 0 ? "0" : "-" + points;
    }

    private static Double parse(String text) {
        try {
            return text == null || text.isBlank() ? null : Double.valueOf(text.strip().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String continentName(String world) {
        String name = Territory.continentOf(world);
        return name == null ? "?" : name;
    }

    // ---- input ----

    private void show(View target) {
        if (view != target) {
            view = target;
            scroll.reset();
            rebuildWidgets();
        }
    }

    private void countOn(boolean onBalak) {
        if (balak != onBalak) {
            balak = onBalak;
            filledFor = null;
            pickedId = null;
            pickedFight = null;
            scroll.reset();
            rebuildWidgets();
        }
    }

    private void pick(Standings.Side side) {
        pickedId = side.id();
        pickedFight = null;
        filledFor = null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && townField != null && townField.isFocused()) {
            BetterLokaClient.config().setCalculatorTown(query);
            BetterLokaClient.standings().refreshSoon();
            BetterLokaClient.fights().refreshSoon();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (window.mouseClicked(click.x(), click.y())) {
            return true;
        }
        if (CalculatorTabs.click(this.font, window, CalculatorTabs.Tab.STRENGTH, click.x(), click.y(), parent)) {
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            boolean inList = click.y() >= scroll.viewportTop() && click.y() < scroll.viewportBottom();
            for (Hit hit : List.copyOf(inList ? hits : fixedHits)) {
                if (hit.contains(click.x(), click.y())) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    hit.action().run();
                    return true;
                }
            }
        }
        if (scroll.mouseClicked(click.x(), click.y())) {
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return scroll.mouseScrolled(mouseX, mouseY, verticalAmount)
                || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        return scroll.mouseDragged(click.y()) || super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        scroll.mouseReleased();
        return super.mouseReleased(click);
    }

    @Override
    public void onClose() {
        if (devInstance == this) {
            devInstance = null;
        }
        this.minecraft.gui.setScreen(parent);
    }

    // ---- drawing ----

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractBackground(context, mouseX, mouseY, delta);
        window.draw(context, this.font, mouseX, mouseY);
        // A card under the list.
        GuiTheme.panel(context, left() - 3, listTop() - 3, contentWidth() + 6, listBottom() - listTop() + 6);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        tip = null;
        CalculatorTabs.draw(context, this.font, window, CalculatorTabs.Tab.STRENGTH, mouseX, mouseY);
        hits.clear();
        fixedHits.clear();

        long now = System.currentTimeMillis();
        StandingsService service = BetterLokaClient.standings();
        FightWatch watch = BetterLokaClient.fights();
        service.poll(now);
        watch.poll(now);
        Standings standings = service.standings();
        resolve(standings);
        fillManual(standings);

        int left = left();
        int width = contentWidth();
        drawChecked(context, service, now, left + width);
        drawTown(context, left, width);
        drawViews(context, left, width);

        context.enableScissor(left, scroll.viewportTop(), left + width, scroll.viewportBottom());
        int height = drawContent(context, standings, service, watch, now);
        context.disableScissor();
        scroll.setContentHeight(height);
        scroll.render(context, mouseX, mouseY);

        drawResult(context, duel(standings), left, resultY(), width);
        if (tip != null) {
            context.setTooltipForNextFrame(this.font, this.font.split(tip, 230), mouseX, mouseY);
        }
    }

    private boolean over(int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** The same, for something in the list, which may be scrolled out of sight. */
    private boolean overInList(int x, int y, int width, int height) {
        return over(x, y, width, height) && mouseY >= scroll.viewportTop() && mouseY < scroll.viewportBottom();
    }

    /** A gold circle with the step's number: what to do first, what then, and where the answer is. */
    private void step(GuiGraphicsExtractor context, int number, int x, int y, boolean done) {
        HelperUi.round(context, x, y, STEP, STEP, STEP / 2, done ? HelperUi.mix(HelperUi.GOLD, HelperUi.WINDOW, 0.45f) : HelperUi.GOLD);
        String text = String.valueOf(number);
        context.text(this.font, text, x + (STEP - this.font.width(text) + 1) / 2, y + 3, 0xFF1A1408, false);
    }

    /** Words twice (or so) the usual size. */
    private void big(GuiGraphicsExtractor context, String text, int x, int y, float scale, int color) {
        var pose = context.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        context.text(this.font, text, 0, 0, color);
        pose.popMatrix();
    }

    private static void icon(GuiGraphicsExtractor context, Item item, int x, int y, int size) {
        var pose = context.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(size / 16f, size / 16f);
        context.item(new ItemStack(item), 0, 0);
        pose.popMatrix();
    }

    private String fit(String text, int width) {
        return this.font.width(text) <= width ? text : this.font.plainSubstrByWidth(text, Math.max(0, width - this.font.width("…"))) + "…";
    }

    // ---- step one: the town ----

    private Component homeWorld() {
        return match == null ? Component.translatable("betterloka.calculator.continent") : Component.literal(continentName(match.side().world()));
    }

    /** The two worlds' switch and the question mark after it. */
    private int worldsWidth() {
        return this.font.width(homeWorld()) + this.font.width("Balak") + 28 + 4 + STEP;
    }

    private void drawTown(GuiGraphicsExtractor context, int left, int width) {
        int y = window.top();
        step(context, 1, left, y + 2, match != null);
        context.text(this.font, Component.translatable("betterloka.calculator.town"), left + STEP + 5, y + 5,
                match == null ? HelperUi.TEXT : HelperUi.MUTED);
        if (query.isBlank() && System.currentTimeMillis() / 500 % 2 == 0) {
            // Nothing works without it, so the empty box asks to be typed in.
            outline(context, townField.getX() - 1, y - 1, townField.getWidth() + 2, 20, HelperUi.GOLD);
        }

        // The worlds on the right, the chosen one lit: Balak has a Strength of its own.
        int right = left + width;
        int helpX = right - STEP;
        boolean overHelp = over(helpX, y + 2, STEP, STEP);
        HelperUi.round(context, helpX, y + 2, STEP, STEP, STEP / 2, overHelp ? HelperUi.CARD_EDGE_HOVER : HelperUi.ICON_TILE);
        context.centeredText(this.font, "?", helpX + STEP / 2, y + 5, overHelp ? HelperUi.GOLD_LIGHT : HelperUi.MUTED);
        if (overHelp) {
            tip = Component.translatable("betterloka.calculator.note");
        }
        int balakW = this.font.width("Balak") + 14;
        int homeW = this.font.width(homeWorld()) + 14;
        int bx = helpX - 4 - balakW;
        int hx = bx - homeW;
        world(context, homeWorld(), hx, y, homeW, false);
        world(context, Component.literal("Balak"), bx, y, balakW, true);

        // Who was found, so it is plain whether the name was understood.
        int fx = townField.getX() + townField.getWidth() + 6;
        int room = hx - 8 - fx;
        if (match != null && room > 40) {
            String name = "✔ " + match.side().name();
            context.text(this.font, fit(name, room), fx, y + 5, YOU);
        }
    }

    private void world(GuiGraphicsExtractor context, Component name, int x, int y, int width, boolean onBalak) {
        boolean chosen = balak == onBalak;
        boolean hover = !chosen && over(x, y, width, 18);
        HelperUi.button(context, x, y, width, 17, hover ? 1f : 0f, true, chosen);
        context.centeredText(this.font, name, x + width / 2, y + 5, chosen ? HelperUi.GOLD_LIGHT : hover ? HelperUi.TEXT : HelperUi.MUTED);
        if (over(x, y, width, 18)) {
            tip = Component.translatable(onBalak ? "betterloka.calculator.count_balak" : "betterloka.calculator.count_continent");
        }
        fixedHits.add(new Hit(x, y, width, 18, () -> countOn(onBalak)));
    }

    private static void outline(GuiGraphicsExtractor context, int x, int y, int width, int height, int color) {
        context.fill(x, y, x + width, y + 1, color);
        context.fill(x, y + height - 1, x + width, y + height, color);
        context.fill(x, y + 1, x + 1, y + height - 1, color);
        context.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    // ---- step two: whom to fight ----

    private void drawViews(GuiGraphicsExtractor context, int left, int width) {
        int y = tabsY();
        step(context, 2, left, y + 2, false);
        int declared = match == null ? 0 : fightsOf(match.side()).size();
        int x = left + STEP + 5;
        int each = (left + width - x - 3 * 4) / 4;
        for (View value : View.values()) {
            int w = value == View.MANUAL ? left + width - x : each;
            boolean chosen = view == value;
            boolean hover = !chosen && over(x, y, w, TAB_H);
            HelperUi.button(context, x, y, w, TAB_H, hover ? 1f : 0f, true, chosen);
            boolean badge = value == View.DECLARED && declared > 0;
            int room = w - 8 - (badge ? 12 : 0);
            String label = Component.translatable(value.key).getString();
            boolean pictured = this.font.width(label) + 15 <= room;
            label = fit(label, room);
            int textW = this.font.width(label) + (pictured ? 15 : 0) + (badge ? 14 : 0);
            int tx = x + (w - textW) / 2;
            if (pictured) {
                icon(context, value.icon, tx, y + 3, 12);
                tx += 15;
            }
            context.text(this.font, label, tx, y + 5, chosen ? HelperUi.GOLD_LIGHT : hover ? HelperUi.TEXT : HelperUi.MUTED);
            if (badge) {
                int bx = tx + this.font.width(label) + 3;
                HelperUi.round(context, bx, y + 4, 11, 10, 5, GuiTheme.BAD);
                context.centeredText(this.font, String.valueOf(Math.min(9, declared)), bx + 6, y + 5, 0xFFFFFFFF);
            }
            if (over(x, y, w, TAB_H)) {
                tip = Component.translatable(value.key + "_tip");
            }
            fixedHits.add(new Hit(x, y, w, TAB_H, () -> show(value)));
            x += w + 4;
        }
    }

    private int drawContent(GuiGraphicsExtractor context, Standings standings, StandingsService service, FightWatch watch, long now) {
        int left = left();
        int width = scroll.contentWidth();
        int top = scroll.contentTop();
        if (view == View.MANUAL) {
            drawManualLabels(context);
            return 1;
        }
        if (standings.isEmpty()) {
            return message(context, service.failed() ? Items.BARRIER : Items.CLOCK, Component.translatable(service.failed()
                    ? "betterloka.calculator.unreachable" : "betterloka.calculator.loading"), service.failed() ? GuiTheme.BAD : HelperUi.TEXT);
        }
        if (query.isBlank()) {
            return message(context, Items.OAK_SIGN, Component.translatable(lookingUp ? "betterloka.calculator.looking_up"
                    : "betterloka.calculator.intro"), HelperUi.TEXT);
        }
        if (match == null) {
            List<String> names = standings.suggestions(query, 14);
            if (names.isEmpty()) {
                return message(context, Items.BARRIER, Component.translatable("betterloka.calculator.no_match", query), GuiTheme.LIVE);
            }
            return drawSuggestions(context, names, left + 4, top + 5, width - 8, mouseX, mouseY) - top;
        }
        return switch (view) {
            case RIVALS -> drawRivals(context, standings, left, top, width);
            case DECLARED -> drawDeclared(context, standings, watch, now, left, top, width);
            case SERIES -> drawSeries(context, standings, left, top, width);
            case MANUAL -> 1;
        };
    }

    /** One picture and one sentence in the middle, for when there is nothing to list. */
    private int message(GuiGraphicsExtractor context, Item item, Component text, int color) {
        List<FormattedCharSequence> lines = this.font.split(text, Math.min(300, contentWidth() - 24));
        int height = 20 + lines.size() * LINE;
        int y = scroll.contentTop() + Math.max(4, (listBottom() - listTop() - height) / 2);
        int cx = left() + contentWidth() / 2;
        icon(context, item, cx - 8, y, 16);
        y += 20;
        for (FormattedCharSequence line : lines) {
            context.centeredText(this.font, line, cx, y, color);
            y += LINE;
        }
        return height + 8;
    }

    /** {@code checked 12 s ago}, top right, red when Loka could not be reached. */
    private void drawChecked(GuiGraphicsExtractor context, StandingsService service, long now, int right) {
        Component text = service.updatedAt() == 0
                ? Component.translatable(service.failed() ? "betterloka.calculator.unreachable" : "betterloka.calculator.loading")
                : Component.translatable("betterloka.fights.checked", FightTiming.clock(now - service.updatedAt()));
        // In the header, left of the tabs, where there is room for it beside the title.
        int x = CalculatorTabs.left(this.font, window) - 10 - this.font.width(text);
        if (x >= window.titleEnd(this.font) + 8) {
            context.text(this.font, text, x, window.y() + (LokaWindow.HEADER - 8) / 2,
                    service.failed() ? GuiTheme.BAD : GuiTheme.MUTED);
        }
    }

    /** Names that fit what was typed, to click on. */
    private int drawSuggestions(GuiGraphicsExtractor context, List<String> names, int left, int y, int width,
                                int mouseX, int mouseY) {
        context.text(this.font, Component.translatable("betterloka.calculator.did_you_mean", query), left, y, GuiTheme.MUTED);
        y += LINE + 2;
        int x = left;
        for (String name : names) {
            int chip = this.font.width(name) + 10;
            if (x + chip > left + width && x > left) {
                x = left;
                y += 16;
            }
            boolean hover = mouseX >= x && mouseX < x + chip && mouseY >= y && mouseY < y + 13;
            GuiTheme.chip(context, x, y, chip, 13, hover ? GuiTheme.ACCENT : Theme.navy(0xFF5A5A6E));
            context.text(this.font, name, x + 5, y + 3, hover ? GuiTheme.ACCENT : GuiTheme.TEXT);
            hits.add(new Hit(x, y, chip, 13, () -> {
                query = name;
                if (townField != null) {
                    townField.setValue(name);
                }
            }));
            x += chip + 4;
        }
        return y + 16;
    }

    /** The world's ranking to pick an opponent from; every row says what the fight is worth. */
    private int drawRivals(GuiGraphicsExtractor context, Standings standings, int left, int y, int width) {
        int top = y;
        Standings.Side you = match.side();
        String world = world();
        Standings.Side chosen = simOpponent(standings);
        double most = 1;
        List<Standings.Row> ranking = standings.ranking(world, you);
        for (Standings.Row row : ranking) {
            most = Math.max(most, row.strength());
        }

        // Columns, from the right: what a loss costs, what a win gives, the Strength with its bar.
        Component winHeading = Component.translatable("betterloka.calculator.col_win");
        Component loseHeading = Component.translatable("betterloka.calculator.col_lose");
        int pill = Math.max(34, Math.max(this.font.width(winHeading), this.font.width(loseHeading)) + 4);
        int loseX = left + width - 4 - pill;
        int winX = loseX - 4 - pill;
        int barW = Math.max(30, Math.min(90, width / 5));
        int barX = winX - 10 - barW;
        int nameX = left + 26;
        int nameW = Math.max(30, barX - 30 - nameX);

        context.text(this.font, fit(Component.translatable("betterloka.calculator.pick").getString(), barX - 30 - left - 4), left + 4, y + 2, HelperUi.GOLD);
        rightText(context, Component.translatable("betterloka.town_finder.strength"), barX + barW, y + 2, HelperUi.MUTED);
        context.centeredText(this.font, winHeading, winX + pill / 2, y + 2, GuiTheme.GOOD);
        context.centeredText(this.font, loseHeading, loseX + pill / 2, y + 2, GuiTheme.BAD);
        y += LINE + 4;

        double yours = you.strengthOn(world);
        for (Standings.Row row : ranking) {
            boolean self = row.side().id().equals(you.id());
            boolean picked = !self && chosen != null && chosen.id().equals(row.side().id());
            boolean hover = !self && overInList(left, y, width, ROW_H);
            int rowW = width - 1;
            if (self) {
                HelperUi.round(context, left, y, rowW, ROW_H - 1, 3, HelperUi.alpha(YOU, 0x28));
            } else if (picked) {
                HelperUi.framed(context, left, y, rowW, ROW_H - 1, 3, HelperUi.CARD_HOVER, HelperUi.GOLD);
            } else if (hover) {
                HelperUi.framed(context, left, y, rowW, ROW_H - 1, 3, HelperUi.CARD_HOVER, HelperUi.CARD_EDGE_HOVER);
            }
            int ty = y + 4;
            context.centeredText(this.font, String.valueOf(row.rank()), left + 13, ty, row.rank() == 1 ? HelperUi.GOLD : HelperUi.MUTED);
            context.text(this.font, fit(row.side().name(), nameW), nameX, ty, self ? YOU : picked ? HelperUi.GOLD_LIGHT : HelperUi.TEXT);
            String strength = number(row.strength());
            context.text(this.font, strength, barX - 4 - this.font.width(strength), ty, self ? YOU : HelperUi.TEXT);
            HelperUi.round(context, barX, ty + 2, barW, 4, 2, HelperUi.CARD_EDGE);
            HelperUi.round(context, barX, ty + 2, (int) Math.max(4, barW * row.strength() / most), 4, 2, self ? YOU : HelperUi.MUTED);
            if (self) {
                context.centeredText(this.font, Component.translatable("betterloka.calculator.you"), (winX + loseX + pill) / 2, ty, YOU);
            } else {
                StrengthMath.Stakes stakes = StrengthMath.stakes(yours, row.strength(), kAgainst(standings, row.side()));
                if (stakes.tooLittle()) {
                    context.centeredText(this.font, fit(Component.translatable("betterloka.calculator.not_allowed").getString(), pill * 2 + 4),
                            (winX + loseX + pill) / 2, ty, HelperUi.FAINT);
                } else {
                    pill(context, gain(stakes.ifFirstWins()), winX, y + 2, pill, GuiTheme.GOOD);
                    pill(context, loss(stakes.ifSecondWins()), loseX, y + 2, pill, GuiTheme.BAD);
                }
                if (hover) {
                    tip = stakes.tooLittle() ? Component.translatable("betterloka.calculator.too_little")
                            : !balak && row.rank() <= 3 ? Component.translatable("betterloka.calculator.players_needed", 5 - row.rank()) : null;
                }
                Standings.Side side = row.side();
                hits.add(new Hit(left, y, width, ROW_H, () -> pick(side)));
            }
            y += ROW_H;
        }
        return y + 2 - top;
    }

    /** A number on a wash of its own colour. */
    private void pill(GuiGraphicsExtractor context, String text, int x, int y, int width, int color) {
        HelperUi.round(context, x, y, width, 12, 4, HelperUi.alpha(color, 0x30));
        context.centeredText(this.font, text, x + width / 2, y + 2, color);
    }

    /** The declared fight the answer below is about: the one clicked, else the first with Strength at stake. */
    private ScheduledFight chosenFight(Standings standings) {
        ScheduledFight first = null;
        for (ScheduledFight fight : fightsOf(match.side())) {
            if (standings.forecast(fight) != null) {
                if (fight.id() != null && fight.id().equals(pickedFight)) {
                    return fight;
                }
                first = first == null ? fight : first;
            }
        }
        return first;
    }

    /** Every fight on the books this side is in, a card each: a sword for an attack, a shield for a defence. */
    private int drawDeclared(GuiGraphicsExtractor context, Standings standings, FightWatch watch, long now, int left, int y, int width) {
        int top = y;
        Standings.Side you = match.side();
        List<ScheduledFight> mine = fightsOf(you);
        if (mine.isEmpty()) {
            return message(context, Items.OAK_SIGN, watch.updatedAt() == 0
                    ? Component.translatable(watch.failed() ? "betterloka.fights.unreachable" : "betterloka.fights.loading")
                    : Component.translatable("betterloka.calculator.no_fights", you.name()), watch.failed() ? GuiTheme.BAD : HelperUi.TEXT);
        }
        ScheduledFight chosen = chosenFight(standings);
        for (ScheduledFight fight : mine) {
            boolean attacking = isSide(you, fight.attackerAllianceId(), fight.attackerTownId());
            Standings.Forecast forecast = standings.forecast(fight);
            boolean picked = fight == chosen;
            boolean hover = overInList(left, y, width, CARD_H);
            HelperUi.framed(context, left, y, width - 1, CARD_H, 4, hover || picked ? HelperUi.CARD_HOVER : HelperUi.CARD,
                    picked ? HelperUi.GOLD : hover ? HelperUi.CARD_EDGE_HOVER : HelperUi.CARD_EDGE);
            HelperUi.round(context, left + 5, y + 5, 24, 24, 4, HelperUi.ICON_TILE);
            icon(context, attacking ? Items.IRON_SWORD : Items.SHIELD, left + 9, y + 9, 16);

            String status = FightsPanel.status(fight, now);
            int right = left + width - 8;
            int numbers = 0;
            if (forecast != null && !forecast.tooLittle()) {
                numbers = 2 * 34 + 4;
                pill(context, gain(attacking ? forecast.attackerWin() : forecast.defenderWin()), right - numbers, y + 18, 34, GuiTheme.GOOD);
                pill(context, loss(attacking ? forecast.defenderWin() : forecast.attackerWin()), right - 34, y + 18, 34, GuiTheme.BAD);
            }
            context.text(this.font, status, right - this.font.width(status), y + 6, FightsPanel.statusColor(fight, now));
            int tx = left + 35;
            String opponent = attacking ? (fight.defended() ? FightsPanel.defenderName(fight)
                    : Component.translatable("betterloka.fights.neutral").getString()) : FightsPanel.attackerName(fight);
            String headline = Component.translatable(attacking ? "betterloka.calculator.you_attack" : "betterloka.calculator.you_defend", opponent).getString();
            context.text(this.font, fit(headline, right - this.font.width(status) - 8 - tx), tx, y + 6, HelperUi.TEXT);
            Component under = Component.literal(FightsPanel.where(fight, null));
            int underColor = HelperUi.MUTED;
            if (forecast == null) {
                under = Component.translatable(!fight.defended()
                        ? (StrengthMath.isBalak(fight.world()) ? "betterloka.calculator.neutral_balak" : "betterloka.calculator.neutral")
                        : !StrengthMath.countsForStrength(fight.world()) ? "betterloka.calculator.rivina"
                        : "betterloka.calculator.unknown_strength");
            } else if (forecast.tooLittle()) {
                under = Component.translatable("betterloka.calculator.not_allowed");
                underColor = GuiTheme.LIVE;
            }
            context.text(this.font, fit(under.getString(), right - (numbers == 0 ? 0 : numbers + 8) - tx), tx, y + 19, underColor);
            if (hover && (forecast == null || forecast.tooLittle())) {
                tip = forecast == null ? under : Component.translatable("betterloka.calculator.too_little");
            }
            if (forecast != null) {
                hits.add(new Hit(left, y, width, CARD_H, () -> pickedFight = fight.id()));
            }
            y += CARD_H + 4;
        }
        return y - top;
    }

    /** {@code #2 → #1}, or just {@code #2} when the fight leaves the side where it was. */
    private static String places(List<Standings.Row> after, Standings.Side side) {
        for (Standings.Row row : after) {
            if (row.side().id().equals(side.id())) {
                return row.before() == row.rank() ? "#" + row.rank() : "#" + row.before() + " → #" + row.rank();
            }
        }
        return "?";
    }

    /**
     * Who the simulation's next fight is against: the side picked in the table, else the other side
     * of a declared fight, else the side just above in the ranking (the one to overtake), else the
     * one just below.
     */
    private Standings.Side simOpponent(Standings standings) {
        String world = world();
        Standings.Side you = match.side();
        List<Standings.Row> ranking = standings.ranking(world, you);
        if (pickedId != null) {
            for (Standings.Row row : ranking) {
                if (row.side().id().equals(pickedId)) {
                    return row.side();
                }
            }
        }
        for (ScheduledFight fight : fightsOf(you)) {
            Standings.Forecast forecast = standings.forecast(fight);
            if (forecast != null && StrengthMath.isBalak(fight.world()) == balak) {
                Standings.Side them = isSide(you, fight.attackerAllianceId(), fight.attackerTownId())
                        ? forecast.defender() : forecast.attacker();
                if (them != null) {
                    return them;
                }
            }
        }
        for (int i = 0; i < ranking.size(); i++) {
            if (ranking.get(i).side().id().equals(you.id())) {
                if (i > 0) {
                    return ranking.get(i - 1).side();
                }
                return i + 1 < ranking.size() ? ranking.get(i + 1).side() : null;
            }
        }
        return null;
    }

    /** The simulation starts over when the side or the world being counted changes. */
    private void keepSimulationFor(String key) {
        if (!key.equals(simulatedFor)) {
            simulated.clear();
            simulatedFor = key;
            simResult = null;
        }
    }

    private void simulate(Standings.Side opponent, int count, boolean win) {
        for (int i = 0; i < count && simulated.size() < Simulation.MAX_FIGHTS; i++) {
            simulated.add(new Simulation.Fight(opponent.id(), win));
        }
        simResult = null;
    }

    private Simulation.Result simulation(Standings standings) {
        String key = simulatedFor + "|" + simulated.size() + "|" + simulated.hashCode();
        if (simResult == null || standings != simStandings || !key.equals(simKey)) {
            simResult = Simulation.run(standings, world(), match.side(), match.town(), List.copyOf(simulated));
            simStandings = standings;
            simKey = key;
        }
        return simResult;
    }

    // ---- several fights in a row ----

    /** Two buttons play the next fight; every one played stands as a bar as high as the Strength it left. */
    private int drawSeries(GuiGraphicsExtractor context, Standings standings, int left, int y, int width) {
        int top = y;
        String world = world();
        keepSimulationFor(match.side().id() + "|" + world);
        Standings.Side opponent = simOpponent(standings);
        if (opponent == null) {
            return message(context, Items.BARRIER, Component.translatable("betterloka.calculator.sim_nobody", continentName(world)), HelperUi.TEXT);
        }
        Simulation.Result result = simulation(standings);
        boolean full = simulated.size() >= Simulation.MAX_FIGHTS;

        // The buttons: green for a win, red for a loss, and the two that take them back.
        int x = left + 2;
        y += 2;
        x = playButton(context, "✔ " + Component.translatable("betterloka.calculator.sim_win").getString(), GuiTheme.GOOD, x, y, !full,
                "betterloka.calculator.sim_win_tip", () -> simulate(opponent, 1, true));
        x = playButton(context, "✘ " + Component.translatable("betterloka.calculator.sim_lose").getString(), GuiTheme.BAD, x, y, !full,
                "betterloka.calculator.sim_lose_tip", () -> simulate(opponent, 1, false));
        x = playButton(context, "✔ ×5", GuiTheme.GOOD, x + 4, y, !full, "betterloka.calculator.sim_win5_tip", () -> simulate(opponent, 5, true));
        x = playButton(context, "✘ ×5", GuiTheme.BAD, x, y, !full, "betterloka.calculator.sim_lose5_tip", () -> simulate(opponent, 5, false));
        x = playButton(context, Component.translatable("betterloka.calculator.sim_undo").getString(), HelperUi.MUTED, x + 4, y,
                !simulated.isEmpty(), null, () -> {
                    simulated.remove(simulated.size() - 1);
                    simResult = null;
                });
        playButton(context, Component.translatable("betterloka.calculator.sim_clear").getString(), HelperUi.MUTED, x, y,
                !simulated.isEmpty(), null, () -> {
                    simulated.clear();
                    simResult = null;
                });
        y += 21;

        // Against whom, and the way to change it.
        String against = Component.translatable("betterloka.calculator.sim_against", opponent.name()).getString();
        Component change = Component.translatable("betterloka.calculator.sim_change");
        int changeW = this.font.width(change) + 10;
        against = fit(against, width - changeW - 14);
        context.text(this.font, against, left + 4, y + 2, HelperUi.TEXT);
        int cx = left + 4 + this.font.width(against) + 6;
        boolean overChange = overInList(cx, y, changeW, 12);
        HelperUi.framed(context, cx, y, changeW, 12, 3, HelperUi.ICON_TILE, overChange ? HelperUi.GOLD : HelperUi.CARD_EDGE_HOVER);
        context.text(this.font, change, cx + 5, y + 2, overChange ? HelperUi.GOLD_LIGHT : HelperUi.MUTED);
        hits.add(new Hit(cx, y, changeW, 12, () -> show(View.RIVALS)));
        y += 17;

        if (result.steps().isEmpty()) {
            return wrap(context, Component.translatable("betterloka.calculator.sim_empty"), left + 4, y, width - 8, HelperUi.MUTED) + 2 - top;
        }

        // Where it all leads, large.
        int net = result.net();
        int netColor = net > 0 ? GuiTheme.GOOD : net < 0 ? GuiTheme.BAD : HelperUi.TEXT;
        String moved = number(result.start()) + " → " + number(result.end());
        big(context, moved, left + 4, y, 1.5f, HelperUi.TEXT);
        int nx = left + 4 + Math.round(this.font.width(moved) * 1.5f) + 8;
        String netText = net == 0 ? "0" : net > 0 ? "+" + net : String.valueOf(net);
        big(context, netText, nx, y, 1.5f, netColor);
        nx += Math.round(this.font.width(netText) * 1.5f) + 12;
        String place = (result.startRank() == result.endRank() ? "#" + result.endRank() : "#" + result.startRank() + " → #" + result.endRank())
                + " · " + continentName(world);
        context.text(this.font, fit(place, left + width - 4 - nx), nx, y + 3, result.endRank() < result.startRank() ? GuiTheme.GOOD
                : result.endRank() > result.startRank() ? GuiTheme.BAD : HelperUi.MUTED);
        y += 17;

        int chart = Math.max(26, Math.min(70, listBottom() - y - 4 - Math.max(0, top - scroll.contentTop())));
        double low = result.start();
        double high = result.start();
        for (Simulation.Step step : result.steps()) {
            low = Math.min(low, step.youAfter());
            high = Math.max(high, step.youAfter());
        }
        double span = Math.max(10, high - low);
        int slot = Math.max(6, Math.min(30, (width - 8) / result.steps().size()));
        int barTop = y + LINE;
        int barRoom = chart - LINE - 6;
        for (Simulation.Step step : result.steps()) {
            int bx = left + 4 + (step.number() - 1) * slot;
            int height = 6 + (int) Math.round(barRoom * (step.youAfter() - low) / span);
            int color = !step.allowed() ? HelperUi.FAINT : step.win() ? GuiTheme.GOOD : GuiTheme.BAD;
            boolean hover = overInList(bx, y, slot, chart);
            int by = barTop + barRoom + 6 - height;
            HelperUi.round(context, bx, by, slot - 2, height, 2, HelperUi.alpha(color, hover ? 0xFF : 0xB0));
            String label = !step.allowed() ? "–" : step.win() ? "+" + step.change() : "-" + step.change();
            if (this.font.width(label) <= slot) {
                context.centeredText(this.font, label, bx + (slot - 2) / 2, by - 9, color);
            }
            if (hover) {
                tip = !step.allowed() ? Component.translatable("betterloka.calculator.sim_step_blocked", step.opponent().name())
                        : Component.translatable(step.win() ? "betterloka.calculator.sim_step_win" : "betterloka.calculator.sim_step_loss",
                                step.number(), step.opponent().name(), number(step.youBefore()), number(step.youAfter()), step.rankAfter());
            }
        }
        y += chart + 2;
        if (full) {
            y = wrap(context, Component.translatable("betterloka.calculator.sim_full", Simulation.MAX_FIGHTS), left + 4, y, width - 8, GuiTheme.LIVE);
        }
        return y + 2 - top;
    }

    /** A coloured button in the list; returns where the next one goes. */
    private int playButton(GuiGraphicsExtractor context, String label, int color, int x, int y, boolean active, String tipKey, Runnable action) {
        int w = this.font.width(label) + 12;
        boolean hover = active && overInList(x, y, w, 17);
        HelperUi.framed(context, x, y, w, 17, 4, HelperUi.mix(HelperUi.ICON_TILE, color, !active ? 0f : hover ? 0.45f : 0.2f),
                !active ? HelperUi.CARD_EDGE : hover ? color : HelperUi.mix(HelperUi.ICON_TILE, color, 0.6f));
        context.text(this.font, label, x + 6, y + 5, active ? HelperUi.TEXT : HelperUi.FAINT);
        if (active) {
            hits.add(new Hit(x, y, w, 17, action));
            if (hover && tipKey != null) {
                tip = Component.translatable(tipKey);
            }
        }
        return x + w + 3;
    }

    // ---- numbers typed by hand ----

    private void drawManualLabels(GuiGraphicsExtractor context) {
        int boxes = balak ? 2 : 3;
        int share = contentWidth() / boxes;
        int y = manualY() - LINE - 3;
        for (int i = 0; i < boxes; i++) {
            Component label = Component.translatable(BOX_LABELS[i]);
            context.centeredText(this.font, label, left() + share * i + share / 2, y, i == 0 ? YOU : i == 1 ? THEM : HelperUi.MUTED);
        }
        int under = manualY() + 18 + 5;
        if (under + LINE <= listBottom()) {
            context.centeredText(this.font, fit(Component.translatable("betterloka.calculator.manual_hint").getString(), contentWidth() - 8),
                    left() + contentWidth() / 2, under, HelperUi.FAINT);
        }
    }

    // ---- step three: the answer ----

    /** The fight the answer is about, by which way of choosing it is open; {@code null} while there is none. */
    private Duel duel(Standings standings) {
        if (view == View.MANUAL) {
            Double you = parse(manualYou);
            Double them = parse(manualThem);
            Double level = parse(manualLevel);
            if (you == null || them == null) {
                return null;
            }
            int k = balak ? StrengthMath.BALAK_K : StrengthMath.kFactor(level == null ? StrengthMath.MAX_TOWN_LEVEL : level);
            StrengthMath.Stakes stakes = StrengthMath.stakes(you, them, k);
            return new Duel(null, Component.translatable("betterloka.calculator.side_you").getString(), you,
                    Component.translatable("betterloka.calculator.side_them").getString(), them, k, stakes.ifFirstWins(),
                    stakes.ifSecondWins(), stakes.tooLittle(), null, null);
        }
        if (match == null || standings.isEmpty()) {
            return null;
        }
        Standings.Side you = match.side();
        if (view == View.DECLARED) {
            ScheduledFight fight = chosenFight(standings);
            if (fight == null) {
                return null;
            }
            Standings.Forecast forecast = standings.forecast(fight);
            boolean attacking = isSide(you, fight.attackerAllianceId(), fight.attackerTownId());
            Standings.Side them = attacking ? forecast.defender() : forecast.attacker();
            int win = attacking ? forecast.attackerWin() : forecast.defenderWin();
            int lose = attacking ? forecast.defenderWin() : forecast.attackerWin();
            return new Duel(fight.world(), you.name(), attacking ? forecast.attackerStrength() : forecast.defenderStrength(),
                    attacking ? FightsPanel.defenderName(fight) : FightsPanel.attackerName(fight),
                    attacking ? forecast.defenderStrength() : forecast.attackerStrength(), forecast.k(), win, lose, forecast.tooLittle(),
                    them == null ? null : places(standings.rankingAfter(fight.world(), you, them, win), you),
                    them == null ? null : places(standings.rankingAfter(fight.world(), them, you, lose), you));
        }
        Standings.Side them = simOpponent(standings);
        if (them == null) {
            return null;
        }
        String world = world();
        double yours = you.strengthOn(world);
        double theirs = them.strengthOn(world);
        Map<String, Double> strengths = new HashMap<>();
        if (view == View.SERIES) {
            keepSimulationFor(you.id() + "|" + world);
            for (Standings.Row row : simulation(standings).ranking()) {
                strengths.put(row.side().id(), row.strength());
            }
            yours = strengths.getOrDefault(you.id(), yours);
            theirs = strengths.getOrDefault(them.id(), theirs);
        }
        int k = kAgainst(standings, them);
        StrengthMath.Stakes stakes = StrengthMath.stakes(yours, theirs, k);
        int now = place(standings, world, strengths, you, them, 0);
        return new Duel(world, you.name(), yours, them.name(), theirs, k, stakes.ifFirstWins(), stakes.ifSecondWins(), stakes.tooLittle(),
                moved(now, place(standings, world, strengths, you, them, stakes.ifFirstWins())),
                moved(now, place(standings, world, strengths, you, them, -stakes.ifSecondWins())));
    }

    private static String moved(int before, int after) {
        return before == after ? "#" + after : "#" + before + " → #" + after;
    }

    /** The place of {@code you} once so much has changed hands with {@code them}. */
    private static int place(Standings standings, String world, Map<String, Double> strengths, Standings.Side you, Standings.Side them, int change) {
        Map<String, Double> after = new HashMap<>(strengths);
        after.put(you.id(), strengths.getOrDefault(you.id(), you.strengthOn(world)) + change);
        after.put(them.id(), strengths.getOrDefault(them.id(), them.strengthOn(world)) - change);
        for (Standings.Row row : standings.rankingWith(world, after, you, them)) {
            if (row.side().id().equals(you.id())) {
                return row.rank();
            }
        }
        return 0;
    }

    /** The two sides against each other, and a tile for either way it can end. */
    private void drawResult(GuiGraphicsExtractor context, Duel duel, int left, int y, int width) {
        HelperUi.framed(context, left - 3, y, width + 6, RESULT_H, 5, HelperUi.SIDEBAR, duel == null ? HelperUi.CARD_EDGE : HelperUi.CARD_EDGE_HOVER);
        step(context, 3, left + 3, y + 5, false);
        if (duel == null) {
            context.text(this.font, Component.translatable("betterloka.calculator.result"), left + 3 + STEP + 5, y + 8, HelperUi.TEXT);
            context.centeredText(this.font, fit(Component.translatable(view == View.MANUAL ? "betterloka.calculator.manual_empty"
                    : "betterloka.calculator.result_empty").getString(), width - 12), left + width / 2, y + 32, HelperUi.FAINT);
            return;
        }
        int sidesW = Math.max(110, Math.min(190, width * 36 / 100));
        int x = left + 5;
        int inner = sidesW - 10;

        // You over them, and between them a rope that says who is stronger.
        String place = view == View.SERIES ? Component.translatable("betterloka.calculator.next_fight").getString()
                : duel.world() == null ? Component.translatable("betterloka.calculator.result").getString() : continentName(duel.world());
        context.text(this.font, fit(place, inner - STEP - 5), x + STEP + 3, y + 8, HelperUi.MUTED);
        String yours = number(duel.yours());
        String theirs = number(duel.theirs());
        context.text(this.font, fit(duel.you(), inner - this.font.width(yours) - 6), x, y + 23, YOU);
        rightText(context, Component.literal(yours), x + inner, y + 23, YOU);
        double all = Math.max(1, duel.yours() + duel.theirs());
        int share = (int) Math.round(inner * Math.max(0.03, Math.min(0.97, duel.yours() / all)));
        context.fill(x, y + 35, x + share, y + 39, YOU);
        context.fill(x + share, y + 35, x + inner, y + 39, THEM);
        context.fill(x + share - 1, y + 33, x + share + 1, y + 41, HelperUi.TEXT);
        context.text(this.font, fit(duel.them(), inner - this.font.width(theirs) - 6), x, y + 43, THEM);
        rightText(context, Component.literal(theirs), x + inner, y + 43, THEM);
        if (over(left, y, sidesW, RESULT_H)) {
            tip = Component.translatable("betterloka.calculator.k_tip", duel.k());
        }

        int tilesX = left + sidesW;
        int tilesW = left + width - 2 - tilesX;
        if (duel.blocked()) {
            HelperUi.framed(context, tilesX, y + 5, tilesW, RESULT_H - 10, 4, HelperUi.mix(HelperUi.CARD, GuiTheme.LIVE, 0.12f), GuiTheme.LIVE);
            icon(context, Items.BARRIER, tilesX + 7, y + 21, 16);
            List<FormattedCharSequence> lines = this.font.split(Component.translatable("betterloka.calculator.blocked"), tilesW - 36);
            int ty = y + 5 + (RESULT_H - 10 - lines.size() * LINE) / 2 + 1;
            for (FormattedCharSequence line : lines) {
                context.text(this.font, line, tilesX + 29, ty, GuiTheme.LIVE);
                ty += LINE;
            }
            if (over(tilesX, y + 5, tilesW, RESULT_H - 10)) {
                tip = Component.translatable("betterloka.calculator.too_little");
            }
            return;
        }
        int tile = (tilesW - 4) / 2;
        drawTile(context, tilesX, y + 5, tile, true, gain(duel.win()), duel.yours() + duel.win(), duel, duel.winPlace());
        drawTile(context, tilesX + tile + 4, y + 5, tilesW - tile - 4, false, loss(duel.lose()), duel.yours() - duel.lose(), duel, duel.losePlace());
    }

    private void drawTile(GuiGraphicsExtractor context, int x, int y, int width, boolean win, String change, double after, Duel duel, String place) {
        int color = win ? GuiTheme.GOOD : GuiTheme.BAD;
        int height = RESULT_H - 10;
        HelperUi.framed(context, x, y, width, height, 4, HelperUi.mix(HelperUi.CARD, color, 0.14f), HelperUi.mix(HelperUi.CARD, color, 0.6f));
        context.text(this.font, fit(Component.translatable(win ? "betterloka.calculator.if_win" : "betterloka.calculator.if_lose").getString(), width - 10),
                x + 6, y + 5, color);
        big(context, change, x + 6, y + 18, 2f, color);
        // To the right of the change, what it comes to.
        String to = number(duel.yours()) + " → " + number(after);
        int right = x + width - 6;
        if (this.font.width(to) + 12 + this.font.width(change) * 2 > width - 12) {
            to = "→ " + number(after);
        }
        rightText(context, Component.literal(to), right, y + 18, HelperUi.TEXT);
        if (place != null && this.font.width(place) + 8 + this.font.width(change) * 2 <= width - 12) {
            rightText(context, Component.literal(place), right, y + 30, place.contains("→") ? color : HelperUi.MUTED);
        }
        if (over(x, y, width, height)) {
            tip = place == null ? Component.translatable("betterloka.calculator.tile_tip", number(duel.yours()), number(after))
                    : Component.translatable("betterloka.calculator.tile_tip_place", number(duel.yours()), number(after), place, continentName(duel.world()));
        }
    }

    private void rightText(GuiGraphicsExtractor context, Component text, int right, int y, int color) {
        context.text(this.font, text, right - this.font.width(text), y, color);
    }

    private int wrap(GuiGraphicsExtractor context, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : this.font.split(text, Math.max(40, width))) {
            context.text(this.font, line, x, y, color);
            y += LINE;
        }
        return y;
    }

    // ---- for the dev diagnostics run ----

    public static void devQuery(String town) {
        query = town;
        if (devInstance != null && devInstance.townField != null) {
            devInstance.townField.setValue(town);
        }
    }

    public static void devBalak(boolean on) {
        if (devInstance != null) {
            devInstance.countOn(on);
        }
    }

    /** Picks the {@code index}th row of the table that is not the player's own. */
    public static void devPick(int index) {
        if (devInstance == null || devInstance.match == null) {
            return;
        }
        int seenRows = 0;
        for (Standings.Row row : BetterLokaClient.standings().standings().ranking(devInstance.world(), devInstance.match.side())) {
            if (!row.side().id().equals(devInstance.match.side().id()) && seenRows++ == index) {
                devInstance.pick(row.side());
            }
        }
    }

    /** Adds fights to the simulation against whoever it would fight next; 0 clears it. */
    public static void devSimulate(int count, boolean win) {
        if (devInstance == null || devInstance.match == null) {
            return;
        }
        if (count == 0) {
            simulated.clear();
            devInstance.simResult = null;
            return;
        }
        Standings.Side opponent = devInstance.simOpponent(BetterLokaClient.standings().standings());
        if (opponent != null) {
            devInstance.simulate(opponent, count, win);
        }
    }

    /** Opens one of the four ways to choose the fight: rivals, declared, series, manual. */
    public static void devView(String name) {
        if (devInstance != null) {
            devInstance.show(View.valueOf(name.toUpperCase(Locale.ROOT)));
        }
    }

    public static void devScroll(double amount) {
        if (devInstance != null) {
            devInstance.scroll.mouseScrolled(devInstance.left() + 10, devInstance.listTop() + 10, amount);
        }
    }

    public static String devState() {
        if (devInstance == null) {
            return "closed";
        }
        Standings.Match match = devInstance.match;
        return "view=" + view + " query=" + query + " match=" + (match == null ? null : match.side().name() + " " + match.side().strength()
                + "/" + match.side().balakStrength()) + " fights=" + (match == null ? 0 : devInstance.fightsOf(match.side()).size())
                + " boxes=" + devInstance.manualYou + "," + devInstance.manualThem + "," + devInstance.manualLevel
                + " simulated=" + simulated.size() + (devInstance.simResult == null ? ""
                : " sim=" + devInstance.simResult.start() + "->" + devInstance.simResult.end() + " #"
                + devInstance.simResult.startRank() + "->#" + devInstance.simResult.endRank());
    }
}
