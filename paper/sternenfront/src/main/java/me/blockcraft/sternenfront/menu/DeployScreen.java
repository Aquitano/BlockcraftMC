package me.blockcraft.sternenfront.menu;

import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.game.AbilityIcon;
import me.blockcraft.sternenfront.game.CombatClass;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Fighter;
import me.blockcraft.sternenfront.game.Spawn;
import me.blockcraft.sternenfront.game.StatIcon;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.reinforcement.Reinforcement;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The deploy screen as its chest title draws it: a window wider and taller than the chest from
 * {@code resourcepack/DeployArt.java}, in one of two views. The unit view has the cards' pictures under the slots that
 * answer clicks and the battle points right of them; the map view has the spawn map in the chest and the spawns' names
 * right of it. Both have the chosen role's loadout left of the slots and a card for the other view's choice under the
 * chest. Under that card three lines stand at fixed places: a notice, the order (who, where and for how much) and
 * when it happens, whose seconds an item draws. The deploy button across the hotbar names what a click does. The
 * title is fixed once the chest is open, so it shows only what changes on the player's own clicks or seldom; the
 * markers show the rest.
 * <p>
 * Every part moves the cursor back by the width it measures for itself, so a part at a wrong x moves nothing else, but
 * one whose width is measured wrongly shifts every part after it. A text line uses the font the pack writes for its
 * height, since a font draws at one height only, and every letter comes from the pack's own sheets: a player's pack
 * that replaces the vanilla letters would otherwise give them widths the server does not know.
 */
final class DeployScreen {

    /** The chest's slots under the cards, which {@code DeployArt} draws at the same places; DeployScreenTest compares them. */
    static final List<Integer> CLASS_CARDS = List.of(9, 14, 27, 32);
    static final int CLASS_CARD_COLUMNS = 4;
    static final int CLASS_CARD_ROWS = 2;
    static final List<Integer> SPECIALS = List.of(45, 48, 51);
    static final int SPECIAL_COLUMNS = 3;
    /** The chest's top-right slot, which answers for the small close mark drawn on the strip above the cards. */
    static final int CLOSE = 8;
    /** The map view's first cell in the chest. */
    static final int MAP = 9;
    /** The card for the other view's choice, from the first slot the menu borrows from the player. */
    static final int SUMMARY_COLUMNS = 9;
    static final int SUMMARY_ROWS = 2;

    static final Key ART = Key.key("blockcraft", "deploy/art");
    private static final int COLUMNS = 9;
    private static final int SLOT = 18;
    private static final int SLOT_LEFT = 8;
    private static final int SLOT_TOP = 18;
    /** Where the chest's title starts, which every part measures from. */
    private static final int ORIGIN = 8;
    private static final int WINDOW_LEFT = -124;
    private static final int CHEST_WIDTH = 176;
    private static final int WINDOW_RIGHT = 300;
    /** Where the header's text starts, right of the window's accent bar. */
    private static final int HEADER_LEFT = -114;
    /** The deploy button across the hotbar: where its icon and its label draw. */
    private static final int BUTTON_LEFT = SLOT_LEFT;
    private static final int BUTTON_WIDTH = COLUMNS * SLOT - 2;
    private static final int BUTTON_TOP = 197;
    private static final int BUTTON_TEXT = BUTTON_TOP + 6;
    /** How far the button's content keeps from its edges. */
    private static final int BUTTON_PADDING = 3;
    /**
     * The three lines between the summary card and the deploy button, centred on the chest and as wide as it allows.
     */
    private static final int NOTICE_TOP = 168;
    private static final int ORDER_TOP = 177;
    private static final int STATUS_TOP = 186;
    static final int LINE_WIDTH = 172;
    /** The countdown's field starts at a multiple of this from the slots' left: an item's edge or its middle. */
    static final int FIELD_STEP = SLOT / 2;
    static final int FIELDS = COLUMNS * 2;
    /** Two digits wide in the label's capitals, so what follows it sits one space after either. */
    private static final int FIELD_WIDTH = 2 * 4;

    private static final int WINDOW = 0xE000;
    private static final int DOSSIERS = 0xE010;
    private static final int CARD_PORTRAITS = 0xE030;
    private static final int CARD_PORTRAIT_ROWS = 0x10;
    private static final int MINIS = 0xE050;
    private static final int CLASS_SELECTION = 0xE060;
    private static final int SPECIAL_SELECTION = 0xE062;
    private static final int SUMMARY_PORTRAITS = 0xE070;
    private static final int LABEL_GLYPHS = 0xE000;
    private static final int ICON_GLYPHS = 0xE100;
    private static final int ABILITY_GLYPHS = 0xE120;
    private static final int BADGE_GLYPHS = 0xE140;
    private static final int DEPLOY_GLYPH = 0xE150;
    private static final int PORTRAIT_WELL = 30;
    /** The summary card under the chest: its top, its lines right of the well, and the word on the bar at its right. */
    private static final int SUMMARY_TOP = 139;
    static final int SUMMARY_HEIGHT = 26;
    /** Where the other view's heading ends, over the card's bar. */
    private static final int OTHER_HEADING_RIGHT = 166;
    /** The header's right end, where a dead player reads who put them here. */
    private static final int HEADER_RIGHT = 290;
    private static final int HEADER_TEXT = 5;
    /** Under the list of spawns, a line every nine pixels: the starred spawn and why it is starred, then the map view's help. */
    private static final int ADVICE_TOP = 145;
    private static final int ADVICE_ROWS = 2;
    private static final int HELP_TOP = 166;
    private static final int HELP_ROWS = 3;
    private static final int LINE_PITCH = 9;
    private static final int SUMMARY_TEXT = SLOT_LEFT + 1 + PORTRAIT_WELL + 2;
    private static final int SUMMARY_WIDTH = 76;
    static final int CHANGE_WIDTH = 46;
    private static final int CHANGE_LEFT = SLOT_LEFT + SUMMARY_COLUMNS * SLOT - 2 - 3 - CHANGE_WIDTH;

    private static final String LABELS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ÄÖÜ-.:!?…/+&%,()·";
    private static final int LABEL_ADVANCE = 4;
    static final int ICON_ADVANCE = 10;
    private static final int ABILITY_ADVANCE = 17;
    private static final int BADGE_ADVANCE = 13;
    private static final int DEPLOY_ADVANCE = 17;
    /** Where the list's rightmost mark stands, and how far apart its marks are. */
    private static final int MARKS_RIGHT = 285;
    private static final int MARK_PITCH = 11;

    /** How many lines of each kind the window has room for. */
    private static final int STAT_ROWS = 4;
    private static final int ABILITY_ROWS = 2;
    private static final int PRICE_ROWS = 2;
    /** An ability's warning stands under its icon, across the panel. */
    private static final int WARNING_DROP = 18;
    private static final int EARNED_ROWS = 2;
    /** Headquarters, posts A to E and the dropship. */
    private static final int MOST_PLACES = 7;
    /** Up to this many spawns the list takes the roomy pitch, more take the tight one. */
    private static final int ROOMY_PLACES = 5;
    private static final int ROOMY_PITCH = 20;
    private static final int TIGHT_PITCH = 15;
    static final int MUTED = 0x9CA6B8;
    static final int WHITE = 0xFFFFFF;
    static final int GOLD = 0xFFD447;
    private static final int GREEN = 0x5BEA6B;
    private static final int RED = 0xFF5B4B;
    private static final int AMBER = 0xFFB830;
    /** The deploy button's dark ink on its yellow, which the countdown's digits share. */
    private static final int BUTTON_INK = 0x1B1E26;

    /** The pack's portraits, in the order of its sheets. */
    enum Portrait {
        KOLONIEN_SOLDIER, KOLONIEN_HEAVY, KOLONIEN_SCOUT, KOLONIEN_MEDIC,
        HEGEMONIE_SOLDIER, HEGEMONIE_HEAVY, HEGEMONIE_SCOUT, HEGEMONIE_MEDIC,
        ARC_TROOPER, COMMANDO_DROID, JEDI, COMMANDER, SITH, BOUNTY_HUNTER, CLONE_COMMANDO;

        static Portrait of(Faction faction, CombatClass combatClass) {
            return valueOf(faction.name() + "_" + combatClass.name());
        }

        static Portrait of(Reinforcement unit) {
            return valueOf(unit.name());
        }

        static Portrait of(Hero hero) {
            return valueOf(hero.name());
        }
    }

    /** A line of the loadout read-out: what it is and how much, with the stat's symbol if it has one. */
    record Stat(String label, String value, Optional<StatIcon> icon) { }

    /** An ability with the action that triggers it, and what its user must know before they pay for it, if anything. */
    record Ability(String name, String action, AbilityIcon icon, Optional<String> warning) { }

    /** Who the player deploys as next, in full. */
    record Role(String kind, String name, Portrait portrait, List<Stat> body, String weapon, List<Ability> abilities,
                List<Stat> price) { }

    record ClassCard(String name, Portrait portrait, List<AbilityIcon> abilities, boolean selected) { }

    /** A reinforcement or hero; {@code open} once the player could pay for it and a slot is free. */
    record Special(String name, Portrait portrait, int cost, boolean open, boolean selected) { }

    /** Whether the player's choice is this spawn: none, chosen but confirmed no longer, or confirmed. */
    enum Selection { NONE, PENDING, CONFIRMED }

    /**
     * A spawn as the list right of the slots names it, with the marks its marker on the map wears: the badge in its
     * owner's colour, outlined while locked, the star for the recommended spawn and the frame of the player's choice,
     * which a locked spawn hides.
     */
    record Place(Spawn spawn, String name, int colour, boolean open, boolean recommended, Selection selection) {

        private Place unmarked() {
            return new Place(spawn, name, colour, true, false, selection);
        }
    }

    /**
     * The notice above the order, if there is one: how the unit view chooses, what happens without a confirmation, or
     * why a click was refused. The order under it stays, so a refusal never hides what the player still gets.
     */
    record Hint(Optional<String> line, Tone tone) {
        enum Tone { HELP, COST, REFUSED }
    }

    /** Whom the player deploys as, where and for how much, in one line. */
    record Order(String text, Tone tone) {
        enum Tone { FREE, PAID, UNPAYABLE, QUEUED }
    }

    /**
     * When the deployment comes, around its seconds, which an item draws since they change while the title cannot: the
     * wait, the automatic deployment with the class it falls back to, or the queued deployment's wait.
     */
    record Status(String before, String after, State state) {
        enum State { WAITING, READY, QUEUED }
    }

    /**
     * {@code killer} is who put the player on this screen and {@code button} what a click on the deploy button does.
     * Beside the map, {@code advice} names the starred spawn and why it is starred, and {@code help} says what a click
     * on a spawn does.
     */
    record View(Faction faction, Fighter.Choosing.Step step, Component title, Optional<String> killer, String button, Order order,
                Status status, Role role, List<ClassCard> classes, List<Special> specials, List<Place> places, Hint hint,
                List<String> advice, List<String> help) {

        /** This view without what the battle flips on its own: which spawns are locked, which one is recommended and why. */
        View withoutSpawnMarks() {
            return new View(faction, step, title, killer, button, order, status, role, classes, specials,
                    places.stream().map(Place::unmarked).toList(), hint, List.of(), help);
        }

        /** Where a click on the deploy button lands the player as the screen shows it: their open choice, else the recommended spawn. */
        Optional<Place> target() {
            return places.stream().filter(place -> place.open() && place.selection() != Selection.NONE).findFirst()
                    .or(() -> places.stream().filter(Place::recommended).findFirst())
                    .or(() -> places.stream().filter(Place::open).findFirst());
        }
    }

    private final Messages messages;
    private final TextComponent.Builder title = Component.text();

    private DeployScreen(Messages messages) {
        this.messages = messages;
    }

    static Component title(Messages messages, View view) {
        var screen = new DeployScreen(messages);
        screen.window(view);
        screen.loadout(view);
        switch (view.step()) {
            case UNIT -> {
                screen.cards(view);
                screen.points(view);
                view.target().ifPresent(target -> screen.summary(view, target));
            }
            case SPAWN -> {
                screen.places(view);
                screen.summary(view.role(), view.specials());
            }
        }
        screen.title.append(UiFont.space(HEADER_LEFT - ORIGIN)).append(UiFont.measured(view.title()));
        return screen.title.build();
    }

    static int x(int slot) {
        return SLOT_LEFT + slot % COLUMNS * SLOT;
    }

    static int y(int slot) {
        return SLOT_TOP + slot / COLUMNS * SLOT;
    }

    /**
     * Where the countdown's field starts, in {@link #FIELD_STEP}s from the slots' left: as near as the steps allow to
     * where it stands with the whole status line centred, and with the line inside the chest.
     */
    static int countdownField(Status status) {
        int margin = (LINE_WIDTH - BUTTON_WIDTH) / 2;
        int lead = labelWidth(status.before()) + LABEL_ADVANCE;
        int width = lead + FIELD_WIDTH + LABEL_ADVANCE + labelWidth(status.after()) - 1;
        int lowest = Math.ceilDiv(lead - margin, FIELD_STEP);
        int highest = Math.floorDiv(BUTTON_WIDTH + margin - width + lead, FIELD_STEP);
        int centred = Math.round(((BUTTON_WIDTH - width) / 2f + lead) / FIELD_STEP);
        return Math.clamp(Math.clamp(centred, lowest, Math.max(lowest, highest)), 0, FIELDS - 1);
    }

    /** The colour of the countdown's digits, which stand out from their line until the deployment is queued. */
    static int digits(Status.State state) {
        return state == Status.State.QUEUED ? GREEN : GOLD;
    }

    private void window(View view) {
        boolean units = view.step() == Fighter.Choosing.Step.UNIT;
        int pieces = WINDOW + (view.faction().ordinal() * Fighter.Choosing.Step.values().length + view.step().ordinal()) * 3;
        art(WINDOW_LEFT, (char) pieces, -WINDOW_LEFT + 1);
        art(0, (char) (pieces + 1), CHEST_WIDTH + 1);
        art(CHEST_WIDTH, (char) (pieces + 2), WINDOW_RIGHT - CHEST_WIDTH + 1);
        label(HEADER_LEFT, -3, plain("faction." + view.faction().key() + ".name"), view.faction().text().value(), 280);
        view.killer().ifPresent(this::killer);
        label(SLOT_LEFT + 3, 21, plain(units ? "deploy.screen.units" : "deploy.screen.spawns"), WHITE, 140);
        icon(x(CLOSE) + 6, 19, Icon.CLOSE, RED);
        String other = plain(units ? "deploy.screen.map" : "deploy.screen.unit");
        label(OTHER_HEADING_RIGHT - labelWidth(other), 130, other, WHITE, 100);
        button(view.button());
        view.hint().line().ifPresent(line -> centred(NOTICE_TOP, line, switch (view.hint().tone()) {
            case HELP -> WHITE;
            case COST -> GOLD;
            case REFUSED -> RED;
        }));
        centred(ORDER_TOP, view.order().text(), switch (view.order().tone()) {
            case FREE -> WHITE;
            case PAID -> GOLD;
            case UNPAYABLE -> RED;
            case QUEUED -> GREEN;
        });
        status(view.status());
    }

    private void centred(int top, String text, int colour) {
        label(CHEST_WIDTH / 2 - Math.min(labelWidth(text), LINE_WIDTH) / 2, top, text, colour, LINE_WIDTH);
    }

    /** At the header's right: who put the player here, the name in the text font since a player's own may hold any letter. */
    private void killer(String name) {
        String by = plain("deploy.screen.killed");
        int left = HEADER_RIGHT - textWidth(name);
        label(left - LABEL_ADVANCE - labelWidth(by), HEADER_TEXT + 2, by, RED, 120);
        text(left, HEADER_TEXT, name, WHITE);
    }

    /** The deploy icon and what a click does, centred on the button. */
    private void button(String action) {
        int room = BUTTON_WIDTH - 2 * BUTTON_PADDING - DEPLOY_ADVANCE - 1;
        int left = BUTTON_LEFT + (BUTTON_WIDTH - DEPLOY_ADVANCE - 1 - Math.min(labelWidth(action), room)) / 2;
        glyph(left, BUTTON_TOP, (char) DEPLOY_GLYPH, DEPLOY_ADVANCE, WHITE);
        label(left + DEPLOY_ADVANCE + 1, BUTTON_TEXT, action, BUTTON_INK, room);
    }

    /** The status around the gap the countdown's item fills. */
    private void status(Status status) {
        int field = SLOT_LEFT + countdownField(status) * FIELD_STEP;
        int colour = status.state() == Status.State.QUEUED ? GREEN : WHITE;
        label(field - LABEL_ADVANCE - labelWidth(status.before()), STATUS_TOP, status.before(), colour, LINE_WIDTH);
        label(field + FIELD_WIDTH + LABEL_ADVANCE, STATUS_TOP, status.after(), colour, LINE_WIDTH);
    }

    private void loadout(View view) {
        var role = view.role();
        label(-117, 21, plain("deploy.screen.loadout"), MUTED, 60);
        label(-7 - Math.min(labelWidth(role.kind()), 48), 21, role.kind(), view.faction().text().value(), 48);
        art(-117, (char) (DOSSIERS + role.portrait().ordinal()), 65);
        for (int index = 0; index < role.body().size() && index < STAT_ROWS; index++) {
            var stat = role.body().get(index);
            label(-48, 32 + index * 16, stat.label(), MUTED, 42);
            text(-48, 39 + index * 16, stat.value(), WHITE);
            int top = 38 + index * 16;
            int x = -46 + textWidth(stat.value());
            stat.icon().ifPresent(icon -> glyph(x, top, icon.glyph(), ICON_ADVANCE, icon.colour()));
        }
        text(-117, 99, role.name(), WHITE);
        label(-117, 114, plain("deploy.screen.weapon"), MUTED, 112);
        label(-117, 122, role.weapon(), WHITE, 112);
        label(-117, 134, plain("deploy.screen.abilities"), MUTED, 112);
        for (int index = 0; index < role.abilities().size() && index < ABILITY_ROWS; index++) {
            var ability = role.abilities().get(index);
            int top = 144 + index * 24;
            glyph(-116, top, (char) (ABILITY_GLYPHS + ability.icon().ordinal()), ABILITY_ADVANCE, WHITE);
            text(-94, top, ability.name(), WHITE);
            label(-94, top + 10, ability.action(), MUTED, 88);
            ability.warning().ifPresent(warning -> label(-117, top + WARNING_DROP, warning, AMBER, 110));
        }
        for (int index = 0; index < role.price().size() && index < PRICE_ROWS; index++) {
            var line = role.price().get(index);
            label(-117, 196 + index * 10, line.label(), MUTED, 72);
            label(-7 - Math.min(labelWidth(line.value()), 50), 196 + index * 10, line.value(), index == 0 ? GOLD : WHITE, 50);
        }
    }

    private void cards(View view) {
        var rows = CLASS_CARDS.stream().map(DeployScreen::y).distinct().toList();
        for (int index = 0; index < view.classes().size() && index < CLASS_CARDS.size(); index++) {
            var card = view.classes().get(index);
            int x = x(CLASS_CARDS.get(index));
            int y = y(CLASS_CARDS.get(index));
            int row = rows.indexOf(y);
            int side = x + 1 + PORTRAIT_WELL + 2;
            art(x + 1, (char) (CARD_PORTRAITS + row * CARD_PORTRAIT_ROWS + card.portrait().ordinal()), PORTRAIT_WELL + 1);
            label(side, y + 4, card.name(), WHITE, 36);
            for (int key = 0; key < card.abilities().size() && key < ABILITY_ROWS; key++) {
                glyph(side + key * (ABILITY_ADVANCE + 1), y + 14, (char) (ABILITY_GLYPHS + card.abilities().get(key).ordinal()),
                        ABILITY_ADVANCE, WHITE);
            }
            if (card.selected()) {
                art(x - 1, (char) (CLASS_SELECTION + row), CLASS_CARD_COLUMNS * SLOT + 1);
            }
        }
        for (int index = 0; index < view.specials().size() && index < SPECIALS.size(); index++) {
            var special = view.specials().get(index);
            int x = x(SPECIALS.get(index));
            int y = y(SPECIALS.get(index));
            int side = x + SLOT - 1;
            art(x + 1, (char) (MINIS + special.portrait().ordinal()), SLOT - 3);
            label(side, y + 3, special.name(), special.open() ? WHITE : MUTED, 34);
            String cost = String.valueOf(special.cost());
            label(side, y + 10, cost, special.open() ? GOLD : RED, 24);
            label(side + 2 + labelWidth(cost), y + 10, plain("deploy.screen.points"), MUTED, 10);
            if (special.selected()) {
                art(x - 1, (char) SPECIAL_SELECTION, SPECIAL_COLUMNS * SLOT + 1);
            }
        }
    }

    /** The player's battle points and what the reinforcement and the heroes cost, with a padlock on what they cannot pay for. */
    private void points(View view) {
        label(182, 21, plain("deploy.screen.points-title"), MUTED, 110);
        var balance = view.role().price().getLast();
        label(182, 32, balance.label(), MUTED, 110);
        text(182, 40, balance.value(), GOLD);
        label(182, 59, plain("deploy.screen.points-for"), MUTED, 110);
        for (int index = 0; index < view.specials().size() && index < SPECIALS.size(); index++) {
            var special = view.specials().get(index);
            int top = 70 + index * 14;
            String cost = plain("deploy.screen.points-value", Formatter.number("points", special.cost()));
            label(182, top, special.name(), special.open() ? WHITE : MUTED, 52);
            label(274 - Math.min(labelWidth(cost), 36), top, cost, special.open() ? GOLD : RED, 36);
            if (!special.open()) {
                icon(MARKS_RIGHT, top - 2, Icon.LOCKED, RED);
            }
        }
        var earned = messages.getLines("deploy.screen.points-earned");
        for (int index = 0; index < earned.size() && index < EARNED_ROWS; index++) {
            label(182, 118 + index * 9, PlainTextComponentSerializer.plainText().serialize(earned.get(index)), MUTED, 110);
        }
    }

    /** A map's few spawns spread out; five posts with the dropship sit closer together. */
    private void places(View view) {
        label(182, 21, plain("deploy.screen.places"), MUTED, 110);
        int count = Math.min(view.places().size(), MOST_PLACES);
        int pitch = count <= ROOMY_PLACES ? ROOMY_PITCH : TIGHT_PITCH;
        for (int index = 0; index < count; index++) {
            var place = view.places().get(index);
            int top = 32 + index * pitch;
            badge(182, top, place);
            text(199, top + 3, place.name(), place.open() ? WHITE : MUTED);
            marks(top + 2, place);
        }
        if (!view.advice().isEmpty()) {
            icon(182, ADVICE_TOP - 1, Icon.RECOMMENDED, GOLD);
            label(182 + ICON_ADVANCE + 2, ADVICE_TOP, view.advice().getFirst(), GOLD, 110 - ICON_ADVANCE - 2);
        }
        for (int index = 1; index < view.advice().size() && index < ADVICE_ROWS; index++) {
            label(182, ADVICE_TOP + index * LINE_PITCH, view.advice().get(index), GOLD, 110);
        }
        for (int index = 0; index < view.help().size() && index < HELP_ROWS; index++) {
            label(182, HELP_TOP + index * LINE_PITCH, view.help().get(index), WHITE, 110);
        }
        label(182, 214, plain("deploy.screen.orientation"), MUTED, 110);
    }

    /** A spawn's mark in a 13-pixel square: a post's letter badge, outlined while locked, or the headquarters' or dropship's symbol. */
    private void badge(int x, int top, Place place) {
        switch (place.spawn()) {
            case Spawn.Headquarters ignored -> icon(x + 2, top + 2, Icon.HEADQUARTERS, place.colour());
            case Spawn.Post post -> glyph(x, top, (char) (BADGE_GLYPHS + post.index() * 2 + (place.open() ? 0 : 1)),
                    BADGE_ADVANCE, place.colour());
            case Spawn.Dropship ignored -> icon(x + 2, top + 2, Icon.DROPSHIP, place.colour());
        }
    }

    /** Under the unit view: where the deploy button lands the player, and how many spawns the map would offer. */
    private void summary(View view, Place target) {
        badge(SLOT_LEFT + 1 + (PORTRAIT_WELL - BADGE_ADVANCE) / 2, SUMMARY_TOP + (SUMMARY_HEIGHT - BADGE_ADVANCE) / 2, target);
        boolean chosen = target.selection() != Selection.NONE;
        var open = Formatter.number("count", view.places().stream().filter(Place::open).count());
        summary(target.name(), plain(chosen ? "deploy.screen.summary.chosen" : "deploy.screen.summary.recommended", open),
                chosen ? GREEN : GOLD, plain("deploy.screen.summary.to-map"));
    }

    /** Under the map view: whom the player deploys as and what that costs, in red while they cannot pay for it. */
    private void summary(Role role, List<Special> specials) {
        art(SLOT_LEFT + 1, (char) (SUMMARY_PORTRAITS + role.portrait().ordinal()), PORTRAIT_WELL + 1);
        var paid = specials.stream().filter(Special::selected).findFirst();
        summary(role.name(), plain("deploy.screen.summary.unit", Placeholder.unparsed("kind", role.kind()),
                        Placeholder.unparsed("cost", role.price().getFirst().value())),
                paid.map(special -> special.open() ? GOLD : RED).orElse(MUTED), plain("deploy.screen.summary.to-units"));
    }

    private void summary(String name, String note, int noteColour, String action) {
        label(SUMMARY_TEXT, SUMMARY_TOP + 6, name, WHITE, SUMMARY_WIDTH);
        label(SUMMARY_TEXT, SUMMARY_TOP + 15, note, noteColour, SUMMARY_WIDTH);
        label(CHANGE_LEFT + 3, SUMMARY_TOP + 10, action, WHITE, CHANGE_WIDTH - 12);
    }

    /** The marks a spawn's marker wears on the map, from the right: the player's choice, then the star; or the padlock. */
    private void marks(int top, Place place) {
        if (!place.open()) {
            icon(MARKS_RIGHT, top, Icon.LOCKED, RED);
            return;
        }
        int x = MARKS_RIGHT;
        if (place.selection() != Selection.NONE) {
            boolean confirmed = place.selection() == Selection.CONFIRMED;
            icon(x, top, confirmed ? Icon.CONFIRMED : Icon.PENDING, confirmed ? GREEN : AMBER);
            x -= MARK_PITCH;
        }
        if (place.recommended()) {
            icon(x, top, Icon.RECOMMENDED, GOLD);
        }
    }

    /** The pictures of the pack's icon sheet, in the order {@code DeployArt} names them. */
    enum Icon {
        HEART, RECOMMENDED, PENDING, CONFIRMED, LOCKED, CONTESTED, HEADQUARTERS, DROPSHIP, DAMAGE, SPEED, RANGE, CLOSE
    }

    private void icon(int x, int top, Icon icon, int colour) {
        glyph(x, top, (char) (ICON_GLYPHS + icon.ordinal()), ICON_ADVANCE, colour);
    }

    private void glyph(int x, int top, char glyph, int advance, int colour) {
        title.append(glyphAt(x, top, glyph, advance, colour));
    }

    private void art(int x, char glyph, int advance) {
        title.append(at(x, Component.text(glyph).font(ART).color(TextColor.color(WHITE)), advance));
    }

    private void label(int x, int top, String text, int colour, int width) {
        title.append(labelAt(x, top, text, colour, width));
    }

    private void text(int x, int top, String text, int colour) {
        String drawable = drawable(text);
        title.append(at(x, Component.text(drawable).font(line(top)).color(TextColor.color(colour)), textWidth(drawable)));
    }

    /** A glyph of the line fonts with its top at {@code top}, for any chest title that starts where this screen's does. */
    static Component glyphAt(int x, int top, char glyph, int advance, int colour) {
        return at(x, Component.text(glyph).font(line(top)).color(TextColor.color(colour)), advance);
    }

    static Component iconAt(int x, int top, Icon icon, int colour) {
        return glyphAt(x, top, (char) (ICON_GLYPHS + icon.ordinal()), ICON_ADVANCE, colour);
    }

    static Component abilityAt(int x, int top, AbilityIcon icon) {
        return glyphAt(x, top, (char) (ABILITY_GLYPHS + icon.ordinal()), ABILITY_ADVANCE, WHITE);
    }

    static Component statAt(int x, int top, StatIcon icon) {
        return glyphAt(x, top, icon.glyph(), ICON_ADVANCE, icon.colour());
    }

    /** {@code text} in the menu tiles' capitals, cut short at {@code width}; whatever they cannot spell shows as a question mark. */
    static Component labelAt(int x, int top, String text, int colour, int width) {
        String capitals = text.toUpperCase(Locale.ROOT);
        String fitted = labelWidth(capitals) <= width ? capitals : capitals.substring(0, Math.max(0, width / LABEL_ADVANCE - 1)) + "…";
        var spelled = new StringBuilder();
        fitted.chars().forEach(character -> spelled.append(character == ' ' ? ' '
                : (char) (LABEL_GLYPHS + (LABELS.indexOf(character) >= 0 ? LABELS.indexOf(character) : LABELS.indexOf('?')))));
        return at(x, Component.text(spelled.toString()).font(line(top)).color(TextColor.color(colour)), labelWidth(fitted));
    }

    private static Component at(int x, Component part, int advance) {
        return Component.text().append(UiFont.space(x - ORIGIN)).append(part).append(UiFont.space(ORIGIN - x - advance)).build();
    }

    static Key line(int top) {
        return Key.key("blockcraft", "deploy/line_" + top);
    }

    /** In capitals, as a label spells it: an ß takes two letters. */
    static int labelWidth(String text) {
        return text.toUpperCase(Locale.ROOT).length() * LABEL_ADVANCE;
    }

    /** The pack's copy of the vanilla ASCII letters and its umlauts; anything else would draw at a width the server cannot know. */
    static String drawable(String text) {
        var drawable = new StringBuilder();
        text.chars().forEach(character -> drawable.append(character >= ' ' && character <= '~' || UiFont.TEXT_ACCENTS.indexOf(character) >= 0
                ? (char) character : '?'));
        return drawable.toString();
    }

    static int textWidth(String text) {
        return UiFont.width(Component.text(drawable(text)));
    }

    private String plain(String key, TagResolver... resolvers) {
        return PlainTextComponentSerializer.plainText().serialize(messages.get(key, resolvers));
    }
}
