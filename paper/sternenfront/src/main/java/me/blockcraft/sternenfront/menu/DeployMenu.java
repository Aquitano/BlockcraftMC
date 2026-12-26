package me.blockcraft.sternenfront.menu;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.MenuState;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.config.SternenfrontConfig;
import me.blockcraft.sternenfront.arena.ArenaFile;
import me.blockcraft.sternenfront.game.AbilityIcon;
import me.blockcraft.sternenfront.game.BattlePlan;
import me.blockcraft.sternenfront.game.Blaster;
import me.blockcraft.sternenfront.game.CombatClass;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Fighter;
import me.blockcraft.sternenfront.game.Posts;
import me.blockcraft.sternenfront.game.Spawn;
import me.blockcraft.sternenfront.game.StatIcon;
import me.blockcraft.sternenfront.game.SternenfrontGame;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.reinforcement.Reinforcement;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static me.blockcraft.sternenfront.menu.DeployScreen.CLASS_CARDS;
import static me.blockcraft.sternenfront.menu.DeployScreen.SPECIALS;

/**
 * Where a dead player chooses whom to deploy as and where, one decision to a view: the class cards, the reinforcement
 * and the heroes in the chest, or the spawns on a map there. Under either, in the player's own inventory, which the
 * menu borrows while it is open, a card names the other view's choice and leads to it, a slot of the row under it draws
 * the seconds of the status line, and the deploy button spans the hotbar. The pack draws {@link DeployScreen} around it. That picture is fixed while the chest is open, so a choice or a change
 * it shows, such as the player's battle points, opens the menu again with a new one. A spawn locking, opening or
 * becoming the recommendation must hold for a while first, since an enemy at a post's edge flips it back and forth and
 * every reopening swallows a click; its marker shows the change at once.
 */
public final class DeployMenu extends Menu {

    private static final int ROWS = 6;
    private static final int CLOSE = DeployScreen.CLOSE;
    private static final int COLUMNS = 9;
    /** The card for the other view's choice, from the first slot the menu borrows from the player. */
    private static final int SUMMARY = ROWS * COLUMNS;
    private static final int SUMMARY_SLOTS = DeployScreen.SUMMARY_COLUMNS * DeployScreen.SUMMARY_ROWS;
    /** The row above the hotbar, where the status line stands and one slot draws its seconds. */
    private static final int STATUS = SUMMARY + 2 * COLUMNS;
    /** The hotbar, all of it the deploy button. */
    private static final int BUTTON = SUMMARY + 3 * COLUMNS;
    private static final int BUTTON_SLOTS = COLUMNS;
    private static final Key COUNTDOWN = Key.key("blockcraft", "deploy/countdown");
    /** The countdown item's places for a digit in each field: the field's left and right, and its middle for one alone. */
    private static final int DIGIT_PLACES = 3;
    private static final long TICKS_PER_SECOND = 20;
    private static final double TO_HEARTS = 2;
    private static final int WHITE = 0xFFFFFF;
    /** Stands for the seconds in a status the screen writes around the countdown's item. */
    private static final String SECONDS = "\u0001";

    private final SternenfrontGame game;
    private final Player viewer;
    private final Optional<DeployScreen.View> shown;
    /** The order this menu's title shows, which is all its button confirms. */
    private final Optional<Fighter.Choosing.Order> order;
    private final Fighter.Choosing.Step step;
    private final Map<Spawn, Integer> mapSlots;
    private final long settleTicks;
    /** A change of spawn marks the title does not show yet, and since when it holds. */
    private Optional<DeployScreen.View> unsettled = Optional.empty();
    private long unsettledSince;

    public DeployMenu(SternenfrontGame game, Player viewer) {
        super(ROWS, game.messages(viewer).get("deploy.title"), true);
        this.game = game;
        this.viewer = viewer;
        this.shown = view();
        this.order = game.deployment().order(viewer);
        this.step = shown.map(DeployScreen.View::step).orElse(Fighter.Choosing.Step.SPAWN);
        this.mapSlots = step == Fighter.Choosing.Step.SPAWN ? shown.map(view -> mapSlots(view.faction())).orElse(Map.of()) : Map.of();
        this.settleTicks = game.config().respawn().screenSettleTicks();
        if (step == Fighter.Choosing.Step.UNIT) {
            CLASS_CARDS.forEach(slot -> area(slot, DeployScreen.CLASS_CARD_COLUMNS, DeployScreen.CLASS_CARD_ROWS));
            SPECIALS.forEach(slot -> area(slot, DeployScreen.SPECIAL_COLUMNS, 1));
        }
        draw();
    }

    @Override
    protected Optional<Component> screen() {
        return shown.map(view -> DeployScreen.title(game.messages(viewer), view));
    }

    /** Shows what changed while the player looks at this menu; a closed one stays closed until they open it again. */
    public void refresh() {
        if (viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
            draw();
        }
    }

    private void draw() {
        var current = view();
        if (current.isEmpty()) {
            return;
        }
        var view = current.get();
        if (reopens(view)) {
            game.deployment().openDeploy(viewer);
            return;
        }
        var faction = view.faction();
        var messages = game.messages(viewer);
        var deployment = game.deployment();
        var state = view.status().state();
        boolean queued = state == DeployScreen.Status.State.QUEUED;
        var suggested = deployment.suggested(viewer);
        var pick = view.specials().stream().filter(DeployScreen.Special::selected).findFirst();
        var role = Component.text(view.role().name(), NamedTextColor.WHITE);
        var as = messages.get("deploy.as", Placeholder.component("unit", role), Placeholder.component("cost", pick
                .map(special -> messages.get("deploy.cost", Formatter.number("cost", special.cost()))).orElseGet(() -> messages.get("deploy.free"))));
        var status = deployment.status(viewer);
        var summary = new ArrayList<>(List.of(status, as));
        if (pick.filter(special -> !special.open()).isPresent()) summary.add(messages.get("deploy.paid-unavailable"));
        summary.add(messages.get(queued ? "deploy.queued" : pick.isPresent() ? "deploy.click-paid"
                : state == DeployScreen.Status.State.WAITING ? "deploy.click-queue" : "deploy.click-deploy"));
        set(CLOSE, Items.of(MenuIcon.TOOL_CLOSE.fallback()).model(MenuIcon.EMPTY_MODEL).name(messages.get("deploy.close"))
                .lore(messages.getLines("deploy.close-lore")).build());
        var button = Items.of(MenuIcon.DEPLOY.fallback()).model(MenuIcon.EMPTY_MODEL).name(Component.text(view.button(), NamedTextColor.YELLOW))
                .lore(summary).build();
        for (int column = 0; column < BUTTON_SLOTS; column++) {
            set(BUTTON + column, button);
        }
        int field = DeployScreen.countdownField(view.status());
        var countdown = Items.of(MenuIcon.DEPLOY.fallback()).model(COUNTDOWN).name(status).build();
        countdown.setData(DataComponentTypes.CUSTOM_MODEL_DATA, countdown(deployment.countdown(viewer), field % 2,
                DeployScreen.digits(state)));
        set(STATUS + field / 2, countdown);
        switch (view.step()) {
            case UNIT -> {
                otherView(Material.COMPASS, messages.get("deploy.to-map"),
                        messages.getLines("deploy.to-map-lore", Placeholder.component("target", targetName(suggested))));
                cards(view, queued);
            }
            case SPAWN -> {
                otherView(Material.IRON_HELMET, messages.get("deploy.to-units"),
                        messages.getLines("deploy.to-units-lore", Placeholder.component("unit", role)));
                var places = view.places().stream().collect(Collectors.toMap(DeployScreen.Place::spawn, place -> place));
                var reason = reason(deployment.recommendation(viewer));
                mapSlots.forEach((spawn, slot) -> set(slot, Optional.ofNullable(places.get(spawn))
                        .map(place -> marker(faction, place, suggested, state, pick.isPresent(), reason)).orElse(null)));
            }
        }
    }

    /** The card under the open view: every slot of it names the other view's choice and leads there. */
    private void otherView(Material fallback, Component name, List<Component> lore) {
        var item = Items.of(fallback).model(MenuIcon.EMPTY_MODEL).name(name).lore(lore).hideAttributes().build();
        for (int slot = SUMMARY; slot < SUMMARY + SUMMARY_SLOTS; slot++) {
            set(slot, item);
        }
    }

    private void cards(DeployScreen.View view, boolean confirmed) {
        var faction = view.faction();
        var messages = game.messages(viewer);
        var classes = CombatClass.values();
        for (int index = 0; index < classes.length && index < CLASS_CARDS.size(); index++) {
            boolean selected = view.classes().get(index).selected();
            var hint = new ArrayList<>(List.of(messages.get(selected ? "class.selected" : "class.select")));
            if (classes[index].weapons(faction).size() > 1) hint.add(messages.get("class.weapon-cycle-deploy"));
            set(CLASS_CARDS.get(index), game.loadouts().forViewer(viewer).card(faction, classes[index], selected, hint));
        }
        set(SPECIALS.getFirst(), game.reinforcementUnits().card(viewer, faction, game.fighter(viewer).reinforcementChoice(faction),
                view.specials().getFirst().selected(), confirmed));
        var heroes = Hero.of(faction);
        for (int index = 0; index < heroes.size() && index + 1 < SPECIALS.size(); index++) {
            set(SPECIALS.get(index + 1), game.heroes().card(viewer, faction, heroes.get(index),
                    view.specials().get(index + 1).selected(), confirmed));
        }
    }

    /**
     * The seconds as the countdown item draws them: in the field that starts at its left edge or {@code half} a slot
     * further, two digits at the field's sides or one in its middle, in {@code colour}.
     */
    private static CustomModelData countdown(long seconds, int half, int colour) {
        var digits = new ArrayList<>(Collections.nCopies(DIGIT_PLACES * 2, ""));
        int first = half * DIGIT_PLACES;
        if (seconds >= 10) {
            digits.set(first, String.valueOf(seconds / 10));
            digits.set(first + 1, String.valueOf(seconds % 10));
        } else {
            digits.set(first + 2, String.valueOf(seconds));
        }
        return CustomModelData.customModelData().addStrings(digits).addColor(Color.fromRGB(colour)).build();
    }

    /**
     * Whether the title no longer shows {@code current}: at once for the player's own choices, and for a change of spawn
     * marks once it held for the settle time.
     */
    private boolean reopens(DeployScreen.View current) {
        if (shown.filter(current::equals).isPresent()) {
            unsettled = Optional.empty();
            return false;
        }
        if (shown.map(DeployScreen.View::withoutSpawnMarks).filter(current.withoutSpawnMarks()::equals).isEmpty()) {
            return true;
        }
        if (unsettled.filter(current::equals).isEmpty()) {
            unsettled = Optional.of(current);
            unsettledSince = game.tick();
        }
        return game.tick() - unsettledSince >= settleTicks;
    }

    /**
     * What the screen shows that changes only on the player's own choices or seldom: who they deploy as, which cards
     * they could pay for, their battle points, and which spawns there are with the marks their markers wear.
     */
    private Optional<DeployScreen.View> view() {
        var faction = game.factionOf(viewer);
        if (faction.isEmpty()) {
            return Optional.empty();
        }
        var side = faction.get();
        var fighter = game.fighter(viewer);
        var picked = fighter.choosing().flatMap(Fighter.Choosing::hero);
        var pickedUnit = fighter.choosing().flatMap(Fighter.Choosing::reinforcement);
        int points = game.heroes().points(viewer);
        var role = picked.map(hero -> heroRole(side, hero, points))
                .or(() -> pickedUnit.map(unit -> unitRole(side, unit, points)))
                .orElseGet(() -> classRole(side, fighter.combatClass(), points));
        var cards = new ArrayList<DeployScreen.ClassCard>();
        for (var combatClass : CombatClass.values()) {
            cards.add(new DeployScreen.ClassCard(plain(combatClass.messageKey(side) + ".short"), DeployScreen.Portrait.of(side, combatClass),
                    combatClass.abilities(side).stream().map(ability -> ability.icon()).toList(),
                    picked.isEmpty() && pickedUnit.isEmpty() && fighter.combatClass() == combatClass));
        }
        var unit = fighter.reinforcementChoice(side);
        var specials = new ArrayList<>(List.of(new DeployScreen.Special(plain("reinforcement." + unit.key() + ".short"),
                DeployScreen.Portrait.of(unit), game.reinforcementUnits().cost(unit),
                game.reinforcementUnits().roster().affordable(viewer.getUniqueId(), side, unit), pickedUnit.filter(unit::equals).isPresent())));
        for (var hero : Hero.of(side)) {
            specials.add(new DeployScreen.Special(plain("hero." + hero.key() + ".short"), DeployScreen.Portrait.of(hero),
                    game.heroes().cost(side), game.heroes().affordable(viewer, side, hero), picked.filter(hero::equals).isPresent()));
        }
        var deployment = game.deployment();
        var recommendation = deployment.recommendation(viewer);
        var recommended = recommendation.spawn();
        var places = new ArrayList<DeployScreen.Place>();
        places.add(place(side, new Spawn.Headquarters(), plain("deploy.headquarters"), recommended));
        for (int index : game.posts().indices()) {
            places.add(place(side, new Spawn.Post(index), plain("deploy.screen.post", game.posts().name(index, game.messages(viewer))), recommended));
        }
        game.front().ifPresent(front -> places.add(place(side, new Spawn.Dropship(), spawnText("deploy.screen.target", new Spawn.Dropship()),
                recommended)));
        var open = fighter.choosing().map(Fighter.Choosing::step).orElse(Fighter.Choosing.Step.SPAWN);
        var state = DeployScreen.Status.State.valueOf(deployment.stage(viewer).name());
        boolean queued = state == DeployScreen.Status.State.QUEUED;
        var pick = specials.stream().filter(DeployScreen.Special::selected).findFirst();
        String who = pick.map(DeployScreen.Special::name).orElseGet(() -> plain(fighter.combatClass().messageKey(side) + ".short"));
        var order = new DeployScreen.Order(plain("deploy.screen.order", Placeholder.unparsed("unit", who),
                Placeholder.unparsed("target", spawnText("deploy.screen.target", deployment.suggested(viewer))),
                Placeholder.unparsed("cost", role.price().getFirst().value())),
                queued ? DeployScreen.Order.Tone.QUEUED : pick.isEmpty() ? DeployScreen.Order.Tone.FREE
                        : pick.get().open() ? DeployScreen.Order.Tone.PAID : DeployScreen.Order.Tone.UNPAYABLE);
        var around = PlainTextComponentSerializer.plainText().serialize(deployment.status(viewer, Placeholder.unparsed("seconds", SECONDS)))
                .split(SECONDS, 2);
        var status = new DeployScreen.Status(around[0].strip(), around[1].strip(), state);
        String stage = state.name().toLowerCase(Locale.ROOT);
        var help = open == Fighter.Choosing.Step.SPAWN && !queued
                ? game.messages(viewer).getLines("deploy.screen.help." + (pick.isPresent() ? "paid" : stage)).stream()
                .map(line -> PlainTextComponentSerializer.plainText().serialize(line)).toList() : List.<String>of();
        String button = pick.filter(ignored -> !queued).map(special -> plain("deploy.screen.button.paid." + stage,
                        Placeholder.unparsed("unit", special.name()), Formatter.number("cost", special.cost())))
                .orElseGet(() -> spawnText("deploy.screen.button." + stage, deployment.suggested(viewer)));
        var advice = List.of(plain("deploy.screen.recommended",
                        Placeholder.unparsed("target", spawnText("deploy.screen.target", recommendation.spawn()))),
                PlainTextComponentSerializer.plainText().serialize(reason(recommendation)));
        return Optional.of(new DeployScreen.View(side, open, game.messages(viewer).get("deploy.title"),
                deployment.killer(viewer).map(name -> PlainTextComponentSerializer.plainText().serialize(name)),
                button, order, status, role, cards, specials, places, hint(open, state, pick), advice, help));
    }

    /** {@code key}'s text for a spawn of this kind: the headquarters, a post by its letter or the landing by its post's. */
    private String spawnText(String key, Spawn spawn) {
        return switch (spawn) {
            case Spawn.Headquarters ignored -> plain(key + ".headquarters");
            case Spawn.Post post -> plain(key + ".post", game.posts().name(post.index(), game.messages(viewer)));
            case Spawn.Dropship ignored -> plain(key + ".dropship", Placeholder.unparsed("letter",
                    game.front().map(front -> Posts.letter(front.post())).orElse("")));
        };
    }

    private DeployScreen.Place place(Faction side, Spawn spawn, String name, Spawn recommended) {
        var choosing = game.fighter(viewer).choosing();
        boolean open = game.deployment().available(side, spawn);
        var selection = choosing.flatMap(Fighter.Choosing::chosen).filter(spawn::equals).isEmpty() ? DeployScreen.Selection.NONE
                : choosing.filter(Fighter.Choosing::confirmed).isPresent() ? DeployScreen.Selection.CONFIRMED : DeployScreen.Selection.PENDING;
        return new DeployScreen.Place(spawn, name, colour(side, spawn), open, open && spawn.equals(recommended), selection);
    }

    /**
     * Why the last click was refused, unless the game rerouted a paid unit since; else that a paid unit lost its
     * confirmation to another spawn; else nothing once
     * the deployment is queued; else, while a paid pick waits for its confirmation, whom the player lands as without
     * one; else over the cards how they choose, and over the map after a fall a tip from the field manual.
     */
    private DeployScreen.Hint hint(Fighter.Choosing.Step open, DeployScreen.Status.State state, Optional<DeployScreen.Special> pick) {
        var deployment = game.deployment();
        var refusal = deployment.refusal(viewer);
        if (refusal.isPresent()) {
            return new DeployScreen.Hint(refusal.map(PlainTextComponentSerializer.plainText()::serialize), DeployScreen.Hint.Tone.REFUSED);
        }
        if (deployment.retargeted(viewer)) {
            return new DeployScreen.Hint(Optional.of(plain("deploy.screen.retargeted")), DeployScreen.Hint.Tone.COST);
        }
        if (state == DeployScreen.Status.State.QUEUED) {
            return new DeployScreen.Hint(Optional.empty(), DeployScreen.Hint.Tone.HELP);
        }
        if (pick.isPresent()) {
            return new DeployScreen.Hint(Optional.of(plain("deploy.screen.fallback", deployment.fallback(viewer))), DeployScreen.Hint.Tone.COST);
        }
        return new DeployScreen.Hint(open == Fighter.Choosing.Step.UNIT ? Optional.of(plain("deploy.screen.hint"))
                : deployment.tip(viewer).map(PlainTextComponentSerializer.plainText()::serialize), DeployScreen.Hint.Tone.HELP);
    }

    /** Why a spawn is the recommended one, in a few words. */
    private Component reason(BattlePlan.Recommendation recommendation) {
        var messages = game.messages(viewer);
        return switch (recommendation.reason()) {
            case BattlePlan.Reason.Attacked ignored -> messages.get("deploy.reason.attacked");
            case BattlePlan.Reason.Taken ignored -> messages.get("deploy.reason.taken");
            case BattlePlan.Reason.Remembered ignored -> messages.get("deploy.reason.remembered");
            case BattlePlan.Reason.Priority ignored -> messages.get("deploy.reason.priority");
            case BattlePlan.Reason.Forward ignored -> messages.get("deploy.reason.forward");
            case BattlePlan.Reason.Nearest nearest -> messages.get("deploy.reason.nearest", game.posts().name(nearest.target(), messages));
            case BattlePlan.Reason.NoSafePost ignored -> messages.get("deploy.reason.no-safe-post");
        };
    }

    /** The colour of a spawn's badge: its owner's, white for a neutral post or the dropship. */
    private int colour(Faction faction, Spawn spawn) {
        return switch (spawn) {
            case Spawn.Headquarters ignored -> faction.text().value();
            case Spawn.Post post -> game.posts().owner(post.index()).map(owner -> owner.text().value()).orElse(WHITE);
            case Spawn.Dropship ignored -> WHITE;
        };
    }

    private DeployScreen.Role classRole(Faction faction, CombatClass combatClass, int points) {
        var blaster = game.fighter(viewer).classBlaster(faction, combatClass);
        var stats = classStats(game.messages(viewer), game.config(), faction, combatClass, blaster);
        return new DeployScreen.Role(plain("deploy.screen.kind.class"), plain(combatClass.messageKey(faction) + ".name"),
                DeployScreen.Portrait.of(faction, combatClass), stats, plain("blaster." + blaster.key() + ".name"),
                abilities(combatClass.abilities(faction).stream().map(ability -> new Named(ability.messageKey(faction), ability.icon())).toList()),
                price(Optional.empty(), points));
    }

    private DeployScreen.Role unitRole(Faction faction, Reinforcement unit, int points) {
        var body = game.reinforcementUnits().stats(unit);
        var stats = new ArrayList<>(List.of(hearts(StatIcon.HEALTH, body.health()), percent(body.speed())));
        stats.addAll(blasterStats(unit.blaster()));
        return new DeployScreen.Role(plain("deploy.screen.kind.reinforcement"), plain("reinforcement." + unit.key() + ".name"),
                DeployScreen.Portrait.of(unit), stats, plain("blaster." + unit.blaster().key() + ".name"),
                abilities(unit.abilities().stream().map(ability -> new Named(ability.messageKey(faction), ability.icon())).toList()),
                price(Optional.of(body.cost()), points));
    }

    /** A hero moves at the natural pace; a blade reaches no farther than a swing, so its range is a dash. */
    private DeployScreen.Role heroRole(Faction faction, Hero hero, int points) {
        var stats = new ArrayList<>(List.of(hearts(StatIcon.HEALTH, game.heroes().config().health(hero)), percent(1)));
        String weapon = switch (hero.weapon()) {
            case Hero.Weapon.Gun gun -> {
                stats.addAll(blasterStats(gun.blaster()));
                yield plain("blaster." + gun.blaster().key() + ".name");
            }
            case Hero.Weapon.Saber ignored -> {
                stats.addAll(List.of(hearts(StatIcon.DAMAGE, game.heroes().config().saber().damage()), none(StatIcon.RANGE)));
                yield plain("hero." + hero.key() + ".weapon");
            }
            case Hero.Weapon.RelicBlade ignored -> {
                stats.addAll(List.of(none(StatIcon.DAMAGE), none(StatIcon.RANGE)));
                yield plain("relic.name");
            }
        };
        return new DeployScreen.Role(plain("deploy.screen.kind.hero"), plain("hero." + hero.key() + ".name"),
                DeployScreen.Portrait.of(hero), stats, weapon,
                abilities(hero.abilities().stream().map(ability -> new Named("hero.ability." + ability.key(), ability.icon())).toList()),
                price(Optional.of(game.heroes().cost(faction)), points));
    }

    private record Named(String key, AbilityIcon icon) { }

    private List<DeployScreen.Ability> abilities(List<Named> named) {
        var actions = abilityActions(game.messages(viewer));
        var abilities = new ArrayList<DeployScreen.Ability>();
        for (int index = 0; index < named.size() && index < actions.size(); index++) {
            String key = named.get(index).key();
            abilities.add(new DeployScreen.Ability(plain(key + ".name"), actions.get(index), named.get(index).icon(),
                    Optional.of(key + ".warning").filter(game.messages(viewer)::has).map(this::plain)));
        }
        return abilities;
    }

    /** How a role's first and second ability are triggered, as the deploy screen and the unit viewer write it. */
    static List<String> abilityActions(Messages messages) {
        return messages.getLines("deploy.screen.ability-actions").stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }

    private List<DeployScreen.Stat> blasterStats(Blaster blaster) {
        return blasterStats(game.messages(viewer), game.config(), blaster);
    }

    /** A class's body and its blaster as the read-out counts them: health, pace, damage and range. */
    static List<DeployScreen.Stat> classStats(Messages messages, SternenfrontConfig config, Faction faction, CombatClass combatClass,
                                              Blaster blaster) {
        var body = config.stats(faction, combatClass);
        var stats = new ArrayList<>(List.of(hearts(messages, StatIcon.HEALTH, body.health()), percent(messages, body.speed())));
        stats.addAll(blasterStats(messages, config, blaster));
        return stats;
    }

    private static List<DeployScreen.Stat> blasterStats(Messages messages, SternenfrontConfig config, Blaster blaster) {
        var stats = config.stats(blaster);
        return List.of(hearts(messages, StatIcon.DAMAGE, stats.damage() * stats.bolts()), stat(messages, StatIcon.RANGE,
                plain(messages, "deploy.screen.value.metres", Formatter.number("value", Math.round(stats.range())))));
    }

    /** Health or damage in hearts, as the game counts both. */
    private DeployScreen.Stat hearts(StatIcon icon, double points) {
        return hearts(game.messages(viewer), icon, points);
    }

    private static DeployScreen.Stat hearts(Messages messages, StatIcon icon, double points) {
        return stat(messages, icon, plain(messages, "deploy.screen.value.hearts", Formatter.number("value", points / TO_HEARTS)));
    }

    private DeployScreen.Stat none(StatIcon icon) {
        return stat(game.messages(viewer), icon, plain("deploy.screen.value.none"));
    }

    private DeployScreen.Stat percent(double speed) {
        return percent(game.messages(viewer), speed);
    }

    private static DeployScreen.Stat percent(Messages messages, double speed) {
        return stat(messages, StatIcon.SPEED, plain(messages, "deploy.screen.value.percent", Formatter.number("value", Math.round(speed * 100))));
    }

    private static DeployScreen.Stat stat(Messages messages, StatIcon icon, String value) {
        return new DeployScreen.Stat(plain(messages, "deploy.screen.stat." + icon.name().toLowerCase(Locale.ROOT)), value, Optional.of(icon));
    }

    private List<DeployScreen.Stat> price(Optional<Integer> cost, int points) {
        return List.of(new DeployScreen.Stat(plain("deploy.screen.cost"), cost.map(value -> plain("deploy.screen.points-value",
                        Formatter.number("points", value))).orElseGet(() -> plain("deploy.screen.free")), Optional.empty()),
                new DeployScreen.Stat(plain("deploy.screen.balance"), plain("deploy.screen.points-value", Formatter.number("points", points)),
                        Optional.empty()));
    }

    private String plain(String key, TagResolver... resolvers) {
        return plain(game.messages(viewer), key, resolvers);
    }

    private static String plain(Messages messages, String key, TagResolver... resolvers) {
        return PlainTextComponentSerializer.plainText().serialize(messages.get(key, resolvers));
    }

    /** Posts and headquarters where the map puts them in the chest, north up and east right, and the dropship in its own cell. */
    private Map<Spawn, Integer> mapSlots(Faction faction) {
        var markers = new ArrayList<TacticalLayout.Marker>();
        var headquarters = game.map().headquarters().get(faction).zone().getCenter();
        markers.add(new TacticalLayout.Marker(new Spawn.Headquarters(), new BattlePlan.Point(headquarters.getX(), headquarters.getZ())));
        for (int index : game.posts().indices()) {
            var center = game.map().posts().get(index).center();
            markers.add(new TacticalLayout.Marker(new Spawn.Post(index), new BattlePlan.Point(center.getX(), center.getZ())));
        }
        var slots = new HashMap<>(TacticalLayout.project(markers, DeployScreen.MAP));
        slots.put(new Spawn.Dropship(), DeployScreen.MAP + TacticalLayout.DROPSHIP_CELL);
        return Map.copyOf(slots);
    }

    /**
     * A spawn's marker. The pack frames the chosen spawn, gold while it waits for a confirmation and green once
     * confirmed, marks the recommended spawn with a star and a locked one with a padlock. The spawn the player will
     * land at says when, in the status line's words. With a {@code paid} unit picked, payable right now or not, a click
     * only takes the spawn as the destination, and the tooltip names the deploy button as the place to confirm. Without the pack its block says
     * what the badge says: a banner for a spawn, glass for a locked one, concrete for a contested one.
     */
    private ItemStack marker(Faction faction, DeployScreen.Place place, Spawn suggested, DeployScreen.Status.State state,
                             boolean paid, Component reason) {
        var messages = game.messages(viewer);
        var deployment = game.deployment();
        var spawn = place.spawn();
        boolean available = place.open();
        var owner = spawn instanceof Spawn.Post post ? game.posts().owner(post.index()) : Optional.of(faction);
        boolean embattled = spawn instanceof Spawn.Post post
                && (game.posts().contested(post.index()) || owner.filter(faction::equals).isPresent() && !available);
        boolean selected = place.selection() != DeployScreen.Selection.NONE;
        boolean confirmed = place.selection() == DeployScreen.Selection.CONFIRMED;
        boolean recommended = place.recommended();
        var lore = new ArrayList<Component>();
        if (!available) lore.add(messages.get("deploy.locked"));
        lore.addAll(state(faction, spawn, owner, available, embattled));
        if (recommended) lore.add(messages.get("deploy.recommended", Placeholder.component("reason", reason)));
        if (available && spawn.equals(suggested)) lore.add(deployment.status(viewer));
        if (available) lore.add(messages.get(confirmed ? "deploy.queued" : paid ? selected ? "deploy.aimed" : "deploy.choose-aim"
                : selected ? "deploy.pending" : state == DeployScreen.Status.State.WAITING ? "deploy.choose-queue" : "deploy.choose-deploy"));
        if (available && paid && !confirmed) lore.add(messages.get("deploy.aim-confirm"));
        var block = spawn instanceof Spawn.Dropship ? Material.FIREWORK_ROCKET : Material.valueOf(owner.map(Faction::blocks)
                .orElse(Faction.NEUTRAL).name() + (embattled ? "_CONCRETE" : available ? "_BANNER" : "_STAINED_GLASS_PANE"));
        var item = Items.of(block).name(spawnName(spawn)).lore(lore).hideAttributes()
                .state(!available ? MenuState.LOCKED : confirmed ? MenuState.ACTIVE : selected ? MenuState.PENDING : MenuState.AVAILABLE);
        if (confirmed && available) {
            item.glow();
        }
        var marker = item.build();
        var look = CustomModelData.customModelData()
                .addString(available && selected ? confirmed ? "chosen" : "pending" : "")
                .addString(!available ? "locked" : recommended ? "recommended" : "");
        switch (spawn) {
            case Spawn.Post post when post.index() < ArenaFile.MAX_POSTS -> {
                boolean filled = embattled ? game.tick() / TICKS_PER_SECOND % 2 == 0 : available;
                Items.of(marker).model(Key.key("blockcraft", "sternenfront/post_" + (char) ('a' + post.index())
                        + (filled ? "_filled" : "_hollow")));
                look.addColor(Color.fromRGB(place.colour()));
            }
            case Spawn.Post ignored -> {
                return marker;
            }
            case Spawn.Headquarters ignored -> {
                Items.of(marker).model(Key.key("blockcraft", "sternenfront/spawn_headquarters_" + faction.blocks().name().toLowerCase(Locale.ROOT)));
                look.addColor(Color.fromRGB(place.colour()));
            }
            case Spawn.Dropship ignored -> {
                Items.of(marker).model(Key.key("blockcraft", "sternenfront/spawn_dropship"));
                look.addColor(Color.fromRGB(place.colour()));
            }
        }
        marker.setData(DataComponentTypes.CUSTOM_MODEL_DATA, look.build());
        return marker;
    }

    /** Who holds a post and whether it is fought over, or why the dropship is closed; the headquarters is always open. */
    private List<Component> state(Faction faction, Spawn spawn, Optional<Faction> owner, boolean available, boolean embattled) {
        var messages = game.messages(viewer);
        return switch (spawn) {
            case Spawn.Headquarters ignored -> List.of();
            case Spawn.Post ignored -> {
                var lines = new ArrayList<>(List.of(messages.get(owner.isEmpty() ? "deploy.post-neutral"
                        : owner.get() == faction ? "deploy.post-own" : "deploy.post-enemy")));
                if (embattled) lines.add(messages.get("deploy.post-contested"));
                yield lines;
            }
            case Spawn.Dropship ignored -> available ? List.of() : List.of(messages.get("deploy.dropship-locked"));
        };
    }

    private Component targetName(Spawn spawn) {
        var messages = game.messages(viewer);
        return switch (spawn) {
            case Spawn.Headquarters ignored -> messages.get("deploy.target-headquarters");
            case Spawn.Post post -> messages.get("deploy.target-post", game.posts().name(post.index(), messages));
            case Spawn.Dropship ignored -> game.front().map(front -> messages.get("deploy.target-dropship", game.posts().name(front.post(), messages)))
                    .orElseGet(() -> messages.get("deploy.dropship-plain"));
        };
    }

    private Component spawnName(Spawn spawn) {
        var messages = game.messages(viewer);
        return switch (spawn) {
            case Spawn.Headquarters ignored -> messages.get("deploy.headquarters");
            case Spawn.Post post -> messages.get("deploy.post", game.posts().name(post.index(), messages));
            case Spawn.Dropship ignored -> game.front().map(front -> messages.get("deploy.dropship", game.posts().name(front.post(), messages)))
                    .orElseGet(() -> messages.get("deploy.dropship-plain"));
        };
    }

    /** A card plays the sound of its own outcome, and a locked spawn its refusal. */
    @Override
    protected boolean automaticClickSound(int slot, InventoryClickEvent event) {
        var faction = game.factionOf(viewer);
        boolean card = step == Fighter.Choosing.Step.UNIT && (CLASS_CARDS.contains(slot) || SPECIALS.contains(slot));
        return !card && spawnAt(slot)
                .filter(spawn -> faction.filter(side -> !game.deployment().available(side, spawn)).isPresent()).isEmpty();
    }

    private Optional<Spawn> spawnAt(int slot) {
        return mapSlots.entrySet().stream().filter(entry -> entry.getValue() == slot).map(Map.Entry::getKey).findFirst();
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (slot == CLOSE) {
            Menu.close(player);
            return;
        }
        if (!game.deployment().deciding(player)) {
            return;
        }
        game.deployment().clearNotice(player);
        if (slot >= BUTTON && slot < BUTTON + BUTTON_SLOTS) {
            order.ifPresent(displayed -> game.deployment().confirm(player, displayed));
            return;
        }
        if (slot >= SUMMARY && slot < SUMMARY + SUMMARY_SLOTS) {
            game.deployment().show(player, step == Fighter.Choosing.Step.UNIT ? Fighter.Choosing.Step.SPAWN : Fighter.Choosing.Step.UNIT);
            return;
        }
        if (step == Fighter.Choosing.Step.SPAWN) {
            spawnAt(slot).ifPresent(spawn -> game.deployment().choose(player, spawn));
            return;
        }
        int classIndex = CLASS_CARDS.indexOf(slot);
        if (classIndex >= 0) {
            var selected = CombatClass.values()[classIndex];
            game.chooseClass(player, selected);
            if (event.isRightClick()) game.cycleWeapon(player);
            return;
        }
        if (slot == SPECIALS.getFirst()) {
            if (event.isRightClick()) {
                game.cycleReinforcement(player);
            } else {
                game.factionOf(player).ifPresent(faction -> game.chooseReinforcement(player, game.fighter(viewer).reinforcementChoice(faction)));
            }
            return;
        }
        int heroIndex = SPECIALS.indexOf(slot) - 1;
        var heroes = game.factionOf(player).map(Hero::of).orElse(List.of());
        if (heroIndex >= 0 && heroIndex < heroes.size()) {
            game.chooseHero(player, heroes.get(heroIndex));
        }
    }
}
