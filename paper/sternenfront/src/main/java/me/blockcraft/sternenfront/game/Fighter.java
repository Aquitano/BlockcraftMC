package me.blockcraft.sternenfront.game;

import me.blockcraft.client.protocol.Heat;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.reinforcement.Reinforcement;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * A player's state in a running round besides their faction: the class they deploy as next, the hero or reinforcement they fight
 * as, whether they are on the field or choosing a spawn, their blaster's heat, and the ticks until which they are
 * protected, hurt last and safe from their next fall.
 */
public final class Fighter {

    private static final long LONG_AGO = Long.MIN_VALUE / 2;

    /**
     * A dead player choosing: from {@code readyTick} on they may deploy, at {@code autoTick} they do. A hero or
     * reinforcement is bought only after explicit confirmation and revalidation at deployment.
     */
    public record Choosing(long readyTick, long autoTick, Optional<Spawn> chosen, Optional<Hero> hero,
                           Optional<Reinforcement> reinforcement, boolean confirmed, Step step) {

        /** Which of the deploy screen's two views the player has open: whom they deploy as, or where. */
        public enum Step { UNIT, SPAWN }

        public Choosing {
            autoTick = Math.max(readyTick, autoTick);
        }

        /** What a click on the deploy button confirms: whom the player deploys as, and where. */
        public record Order(Spawn spawn, Optional<Hero> hero, Optional<Reinforcement> reinforcement) { }

        /** The order the deploy screen shows while the game would send the player to {@code spawn}. */
        public Order order(Spawn spawn) {
            return new Order(spawn, hero, reinforcement);
        }

        /**
         * A click on the deploy button of a screen that showed {@code displayed}, while the order stands at {@code live}.
         * Empty when the two differ: the click confirmed something the player no longer gets, so it confirms nothing.
         */
        public Optional<Choosing> confirm(Order displayed, Order live) {
            return Optional.of(displayed).filter(live::equals).map(order -> choose(order.spawn()));
        }

        /** After a death the spawn is the question, so the map is what opens. */
        public static Choosing begin(long readyTick, long autoTick) {
            return new Choosing(readyTick, autoTick, Optional.empty(), Optional.empty(), Optional.empty(), false, Step.SPAWN);
        }

        public boolean manualReady(long tick) {
            return tick >= readyTick && chosen.isPresent() && confirmed;
        }

        public Optional<Hero> confirmedHero() {
            return hero.filter(ignored -> confirmed);
        }

        public Optional<Reinforcement> confirmedReinforcement() {
            return reinforcement.filter(ignored -> confirmed);
        }

        public Choosing choose(Spawn spawn) {
            return new Choosing(readyTick, autoTick, Optional.of(spawn), hero, reinforcement, true, step);
        }

        /** A destination that waits for the deploy button, as a paid unit's does. */
        public Choosing aim(Spawn spawn) {
            return new Choosing(readyTick, autoTick, Optional.of(spawn), hero, reinforcement, false, step);
        }

        /** Whether a hero or a reinforcement is picked, payable right now or not: only the deploy button confirms its cost. */
        public boolean paid() {
            return hero.isPresent() || reinforcement.isPresent();
        }

        /**
         * A click on a spawn's marker. A free class deploys there. A paid pick only takes the spawn as its destination:
         * the destination it was confirmed for keeps the confirmation, another one needs it again.
         */
        public Choosing mark(Spawn spawn) {
            if (!paid()) {
                return choose(spawn);
            }
            return confirmed && chosen.equals(Optional.of(spawn)) ? this : aim(spawn);
        }

        /**
         * The game moved the destination to {@code spawn}. A paid pick was confirmed for the old one only, so it needs
         * another confirmation; a free class goes on as it was.
         */
        public Choosing reroute(Spawn spawn) {
            return paid() ? aim(spawn) : this;
        }

        public Choosing show(Step step) {
            return new Choosing(readyTick, autoTick, chosen, hero, reinforcement, confirmed, step);
        }

        /** More time to plan, never less. */
        public Choosing extend(long autoTick) {
            return new Choosing(readyTick, Math.max(this.autoTick, autoTick), chosen, hero, reinforcement, confirmed, step);
        }

        public Choosing retry(long autoTick) {
            return new Choosing(readyTick, autoTick, chosen, hero, reinforcement, false, step);
        }

        public Choosing pick(Optional<Hero> hero) {
            return new Choosing(readyTick, autoTick, chosen, hero, Optional.empty(),
                    confirmed && reinforcement.isEmpty() && this.hero.equals(hero), step);
        }

        public Choosing pick(Reinforcement unit) {
            return new Choosing(readyTick, autoTick, chosen, Optional.empty(), Optional.of(unit),
                    confirmed && hero.isEmpty() && reinforcement.filter(unit::equals).isPresent(), step);
        }
    }

    private CombatClass combatClass = CombatClass.SOLDIER;
    /** The class the lobby's unit viewer shows, which decides nothing. */
    private CombatClass preview = CombatClass.SOLDIER;
    private Blaster soldierWeapon = Blaster.CARBINE;
    private Reinforcement republicReinforcement = Reinforcement.ARC_TROOPER;
    private Optional<Choosing> choosing = Optional.empty();
    private Heat heat;
    private long protectedUntil;
    private long lastHurt = LONG_AGO;
    private long fallSafeUntil;
    private long sprintedAt = LONG_AGO;
    private boolean aimRaised;
    private long scopedSince = LONG_AGO;
    private final ClientShots shots = new ClientShots();
    private long spreadSeed = ThreadLocalRandom.current().nextLong();
    private final Map<Ability, Charges> charges = new EnumMap<>(Ability.class);
    private final Function<Ability, Charges> freshCharges;
    private Optional<Hero> hero = Optional.empty();
    private Optional<Reinforcement> reinforcement = Optional.empty();

    public Fighter(Heat.Rules heatRules, Function<Ability, Charges> freshCharges) {
        this.heat = new Heat(heatRules);
        this.freshCharges = freshCharges;
    }

    public CombatClass preview() {
        return preview;
    }

    public void preview(CombatClass preview) {
        this.preview = preview;
    }

    public CombatClass combatClass() {
        return combatClass;
    }

    public void combatClass(CombatClass combatClass) {
        this.combatClass = combatClass;
        this.preview = combatClass;
    }

    public Optional<Choosing> choosing() {
        return choosing;
    }

    public void choosing(Optional<Choosing> choosing) {
        this.choosing = choosing;
    }

    public boolean onField() {
        return choosing.isEmpty();
    }

    public Heat heat() {
        return heat;
    }

    /** A fresh deploy: a cold gun, unhurt, protection until {@code protectedUntil}, as {@code hero} or as the class. */
    public void deployed(Heat.Rules heatRules, long protectedUntil, Optional<Hero> hero) {
        this.choosing = Optional.empty();
        this.heat = new Heat(heatRules);
        this.protectedUntil = protectedUntil;
        this.lastHurt = LONG_AGO;
        this.fallSafeUntil = 0;
        this.sprintedAt = LONG_AGO;
        this.aimRaised = false;
        this.scopedSince = LONG_AGO;
        this.spreadSeed = ThreadLocalRandom.current().nextLong();
        this.charges.clear();
        this.hero = hero;
        this.reinforcement = Optional.empty();
        this.shots.deployed();
    }

    /** The uses of a class ability left in this life, full on each deployment. */
    public Charges charges(Ability ability) {
        return charges.computeIfAbsent(ability, freshCharges);
    }

    public void sprinted(long tick) {
        sprintedAt = tick;
    }

    public long sprintedAt() {
        return sprintedAt;
    }

    /** The client mod says whether right click is down with a blaster in hand. */
    public void aim(boolean raised) {
        aimRaised = raised;
    }

    public boolean aimRaised() {
        return aimRaised;
    }

    /** The shots the client mod reported, numbered across lives. */
    public ClientShots shots() {
        return shots;
    }

    /** What this life's shots scatter by, drawn anew at each deployment so a client never picks its own. */
    public long spreadSeed() {
        return spreadSeed;
    }

    /** Marks each tick whether the player looks through a scope, so its settling counts from when they raised it. */
    public void scoping(long tick, boolean scoped) {
        if (!scoped) {
            scopedSince = LONG_AGO;
        } else if (scopedSince == LONG_AGO) {
            scopedSince = tick;
        }
    }

    public OptionalInt scopedTicks(long tick) {
        return scopedSince == LONG_AGO ? OptionalInt.empty() : OptionalInt.of((int) Math.min(Integer.MAX_VALUE, tick - scopedSince));
    }

    public boolean isProtected(long tick) {
        return tick < protectedUntil;
    }

    public void endProtection() {
        protectedUntil = 0;
    }

    public long lastHurt() {
        return lastHurt;
    }

    public void hurt(long tick) {
        lastHurt = tick;
    }

    public boolean fallSafe(long tick) {
        return tick < fallSafeUntil;
    }

    public void makeFallSafeUntil(long tick) {
        fallSafeUntil = tick;
    }

    public Optional<Hero> hero() {
        return hero;
    }

    public void hero(Optional<Hero> hero) {
        this.hero = hero;
        this.reinforcement = Optional.empty();
    }

    public Optional<Reinforcement> reinforcement() {
        return reinforcement;
    }

    public void reinforcement(Optional<Reinforcement> reinforcement) {
        this.reinforcement = reinforcement;
        if (reinforcement.isPresent()) {
            hero = Optional.empty();
        }
    }

    public Blaster classBlaster(Faction faction, CombatClass role) {
        return role.weapons(faction).contains(soldierWeapon) ? soldierWeapon : role.blaster(faction);
    }

    public void cycleWeapon(Faction faction, CombatClass role) {
        var weapons = role.weapons(faction);
        if (weapons.size() > 1) {
            soldierWeapon = weapons.get((weapons.indexOf(soldierWeapon) + 1) % weapons.size());
        }
    }

    public Reinforcement reinforcementChoice(Faction faction) {
        return faction == Faction.KOLONIEN ? republicReinforcement : Reinforcement.COMMANDO_DROID;
    }

    /** Switches the Republic card to its other unit; false for the Separatists, whose card has only one. */
    public boolean cycleReinforcement(Faction faction) {
        if (faction != Faction.KOLONIEN) {
            return false;
        }
        republicReinforcement = republicReinforcement == Reinforcement.ARC_TROOPER
                ? Reinforcement.CLONE_COMMANDO : Reinforcement.ARC_TROOPER;
        choosing = choosing.map(current -> current.reinforcement().isPresent() ? current.pick(republicReinforcement) : current);
        return true;
    }

    public List<Ability> abilities(Faction faction) {
        return hero.isPresent() ? List.of() : reinforcement.map(Reinforcement::abilities).orElseGet(() -> combatClass.abilities(faction));
    }

    /** The current unit's blaster, or none for a blade. */
    public Optional<Blaster> blaster(Faction faction) {
        if (hero.isPresent()) {
            return hero.map(Hero::weapon).filter(Hero.Weapon.Gun.class::isInstance).map(Hero.Weapon.Gun.class::cast).map(Hero.Weapon.Gun::blaster);
        }
        return reinforcement.map(Reinforcement::blaster).or(() -> Optional.of(classBlaster(faction, combatClass)));
    }
}
