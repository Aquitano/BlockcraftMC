package me.blockcraft.zombies.game;

import me.blockcraft.zombies.arena.StationKind;
import me.blockcraft.zombies.game.boss.BossFight;
import me.blockcraft.zombies.game.boss.BossSpec;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * What /zdebug forces in a round, so staff test a feature without playing up to it. Every change marks the round, and
 * its console line then says that it was forced.
 */
public final class DebugControls {

    /** What a forced change did, or why it was refused. */
    public record Reply(boolean ok, String text) { }

    /** The Kammer 7 steps /zdebug skips to, each played as if the team had done the ones before it. */
    public enum QuestStep {
        HOOK(QuestProgress.Step.SEARCH), PARTS(QuestProgress.Step.REPAIR), REPAIR(QuestProgress.Step.READY),
        BOARD(QuestProgress.Step.BOARDING), RIDE(QuestProgress.Step.DESCENT), BREAKOUT(QuestProgress.Step.FIGHT);

        private final QuestProgress.Step reaches;

        QuestStep(QuestProgress.Step reaches) {
            this.reaches = reaches;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final double AHEAD = 5;
    private final ZombiesGame game;
    private final Set<UUID> gods = new HashSet<>();
    private final Set<UUID> tracing = new HashSet<>();
    private Optional<Difficulty> difficulty = Optional.empty();
    private Optional<String> situation = Optional.empty();
    private boolean used;

    DebugControls(ZombiesGame game) {
        this.game = game;
    }

    boolean used() {
        return used;
    }

    boolean godMode(Player player) {
        return gods.contains(player.getUniqueId());
    }

    Optional<Difficulty> difficulty() {
        return difficulty;
    }

    Optional<String> situation() {
        return situation;
    }

    /** Who reads the bosses' choices in chat. */
    List<Player> tracers() {
        return tracing.isEmpty() ? List.of() : tracing.stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList();
    }

    void forget(Player player) {
        gods.remove(player.getUniqueId());
        tracing.remove(player.getUniqueId());
    }

    void end() {
        gods.clear();
    }

    public Reply info() {
        if (game.isLobby()) {
            return shown("Lobby; the next round plays " + difficulty.map(Difficulty::key).orElse("the voted difficulty") + " and "
                    + situation.orElse("a drawn situation"));
        }
        if (!game.running()) {
            return idle();
        }
        var rules = game.rules();
        var lines = new ArrayList<String>();
        lines.add(String.format(Locale.ROOT, "%s, wave %d/%d (%s), %s, %s", game.arena().name(), game.wave(), game.config().waves().total(),
                game.inWave() ? "wave" : "intermission", game.difficulty().key(), game.situation()));
        lines.add(String.format(Locale.ROOT, "Rules: health x%.2f, damage x%.2f, spawn gap x%.2f, specials %+d waves, gold x%.2f, coins x%.2f, "
                        + "drops x%.2f, reserve x%.2f, events x%.2f", rules.health(), rules.damage(), rules.spawnTicks(), rules.specialsEarlier(),
                rules.gold(), rules.coins(), rules.dropChance(), rules.reserve(), rules.eventChance()));
        lines.add(String.format(Locale.ROOT, "Enemies: %d alive, %d left; power %s; event %s", game.enemies().living().size(),
                game.enemies().remaining(), game.powered() ? "on" : game.powerBought() ? "out" : "off",
                game.events().current().map(WaveEvent.Kind::key).orElse("none")));
        game.quest().ifPresent(quest -> lines.add("Kammer 7: " + quest.status()));
        for (var fight : bosses()) {
            lines.add(String.format(Locale.ROOT, "Boss %s: phase %d/%d, %.0f%% health, %s", fight.key(), fight.phase(), fight.phases(),
                    100 * fight.healthShare(), fight.describe()));
        }
        if (!gods.isEmpty()) {
            lines.add("God mode: " + gods.stream().map(Bukkit::getPlayer).filter(Objects::nonNull).map(Player::getName).collect(Collectors.joining(", ")));
        }
        return shown(String.join("\n", lines));
    }

    public Reply wave(int number) {
        if (!game.running()) {
            return idle();
        }
        int total = game.config().waves().total();
        if (number < 1 || number > total) {
            return refused("Waves run from 1 to " + total);
        }
        used = true;
        game.startWave(number);
        return done("Wave " + number + " started");
    }

    public Reply skipWave() {
        if (!game.inWave()) {
            return refused("No wave is running");
        }
        game.enemies().clear();
        return done("Wave " + game.wave() + " cleared");
    }

    /** {@code count} enemies of {@code kind} join the wave, starting the next one in an intermission; a boss comes in front of the caller. */
    public Reply spawn(Player caller, EnemyKind kind, int count) {
        if (!game.running()) {
            return idle();
        }
        boolean boss = game.enemies().abilities().boss(kind);
        if (boss && !caller.getWorld().equals(game.arena().world())) {
            return refused("Stand in the arena to spawn a boss");
        }
        var windows = game.arena().activeWindows();
        if (windows.isEmpty()) {
            return refused("No window is open to spawn through");
        }
        var place = ahead(caller);
        if (boss && place.isEmpty()) {
            return refused("Stand in an open room of the arena to call a boss");
        }
        if (!game.inWave()) {
            used = true;
            game.startWave(game.wave() + 1);
        }
        int spawned = 0;
        for (int each = 0; each < count; each++) {
            var window = windows.get(ThreadLocalRandom.current().nextInt(windows.size()));
            boolean came = boss ? game.enemies().summonBoss(kind, place.orElseThrow()).isPresent()
                    : game.enemies().summon(kind, window, window.spawn(), false) != null;
            if (came) {
                spawned++;
            }
        }
        return spawned == 0 ? refused("No " + kind.key() + " could spawn") : done(spawned + " " + kind.key() + " in wave " + game.wave());
    }

    public Reply bossPhase(Player caller, int phase) {
        return nearestBoss(caller).map(fight -> fight.drop(phase) ? done(fight.key() + " enters phase " + phase)
                : refused(fight.key() + " fights in phase " + fight.phase() + " of " + fight.phases() + " and only moves on to a later one"))
                .orElseGet(DebugControls::noBoss);
    }

    public Reply killBoss(Player caller) {
        return nearestBoss(caller).map(fight -> {
            fight.mob().setHealth(0);
            return done(fight.key() + " killed");
        }).orElseGet(DebugControls::noBoss);
    }

    public Reply bossMove(Player caller, String move) {
        return nearestBoss(caller).map(fight -> fight.force(move) ? done(fight.key() + " plays " + move + " next, without its follow-ups")
                : lacks(fight, move)).orElseGet(DebugControls::noBoss);
    }

    public Reply bossString(Player caller, String move) {
        return nearestBoss(caller).map(fight -> fight.forceString(move) ? done(fight.key() + " plays the string from " + move + " next")
                : lacks(fight, move)).orElseGet(DebugControls::noBoss);
    }

    /** Sets the nearest boss's stance to {@code percent} of its full stance; at 0 it collapses at its next opening. */
    public Reply bossStance(Player caller, int percent) {
        return nearestBoss(caller).map(fight -> {
            fight.stance(percent / 100.0, game.tickNumber());
            return done(fight.key() + ": " + fight.describe());
        }).orElseGet(DebugControls::noBoss);
    }

    /** Toggles a chat line for the caller on every choice a boss makes: its move and why, its target and its stance. */
    public Reply bossTrace(Player caller) {
        if (tracing.remove(caller.getUniqueId())) {
            return shown("Boss trace off");
        }
        tracing.add(caller.getUniqueId());
        return shown("Boss trace on");
    }

    /** The next fight of each boss follows {@code specs}, read afresh from config.yml; a running one keeps its own. */
    public Reply reloadBosses(Map<EnemyKind, BossSpec> specs) {
        if (!game.running()) {
            return idle();
        }
        try {
            game.enemies().abilities().bosses().reload(specs);
        } catch (IllegalStateException refusal) {
            return refused(refusal.getMessage());
        }
        return done("Reloaded bosses for the next fight: " + specs.keySet().stream().map(EnemyKind::key).sorted().collect(Collectors.joining(", ")));
    }

    /** The moves every boss of this run knows, for the command to suggest. */
    public List<String> bossMoves() {
        if (!game.running()) {
            return List.of();
        }
        return game.enemies().abilities().bosses().specs().values().stream().flatMap(spec -> spec.moves().keySet().stream())
                .distinct().sorted().toList();
    }

    private static Reply lacks(BossFight fight, String move) {
        return refused(fight.key() + " has no " + move + "; it has " + String.join(", ", fight.moves().stream().sorted().toList()));
    }

    public Reply quest(Player caller, QuestStep step) {
        if (!game.running()) {
            return idle();
        }
        var found = game.quest();
        if (found.isEmpty()) {
            return noQuest();
        }
        var quest = found.get();
        var before = quest.step();
        if (before.compareTo(step.reaches) >= 0) {
            return refused("Kammer 7 is past " + step.key() + " already: " + quest.status());
        }
        if (step.compareTo(QuestStep.BOARD) >= 0 && game.wave() == 0) {
            used = true;
            game.startWave(1);
        }
        var reached = quest.skipTo(step.reaches, caller);
        if (reached == before) {
            return refused("Kammer 7 cannot move on: " + quest.status());
        }
        return done((reached == step.reaches ? "Kammer 7: " : "Kammer 7 stopped short: ") + quest.status());
    }

    public Reply questStatus() {
        if (!game.running()) {
            return idle();
        }
        return game.quest().map(quest -> shown("Kammer 7: " + quest.status())).orElseGet(DebugControls::noQuest);
    }

    public Reply power() {
        if (!game.running()) {
            return idle();
        }
        if (game.powerBought()) {
            return refused("The power is on already");
        }
        return game.arena().stations().stream().filter(station -> station.kind() == StationKind.POWER).findFirst().map(generator -> {
            game.powerOn(generator);
            return done("Power on");
        }).orElseGet(() -> refused("This map has no generator"));
    }

    public Reply doors() {
        if (!game.running()) {
            return idle();
        }
        var arena = game.arena();
        var closed = arena.doors().stream().filter(door -> !arena.opened(door)).toList();
        closed.forEach(game::openDoor);
        arena.rooms().forEach(room -> arena.unlock(room.id()));
        return done("Opened " + closed.size() + " doors; every room is unlocked");
    }

    public Reply gold(Player caller, int amount) {
        return survivor(caller).map(survivor -> {
            survivor.addGold(amount);
            game.refreshSidebar();
            return done("Gold: " + survivor.gold());
        }).orElseGet(DebugControls::notPlaying);
    }

    /** No damage reaches the caller, so they cannot go down either, until they toggle it off, leave or the round ends. */
    public Reply god(Player caller) {
        if (survivor(caller).isEmpty()) {
            return notPlaying();
        }
        if (gods.remove(caller.getUniqueId())) {
            return done("God mode off");
        }
        gods.add(caller.getUniqueId());
        return done("God mode on");
    }

    public Reply heal(Player caller) {
        if (survivor(caller).isEmpty()) {
            return notPlaying();
        }
        game.heal(caller);
        return done("Healed");
    }

    public Reply powerup(Player caller, ZombiesGame.Powerup kind) {
        if (survivor(caller).isEmpty() || !caller.getWorld().equals(game.arena().world())) {
            return notPlaying();
        }
        game.drop(kind, caller.getLocation());
        return done(kind.key() + " dropped at your feet");
    }

    public Reply grenades(Player caller, int count) {
        return survivor(caller).map(survivor -> {
            game.grenades().give(caller, count);
            return done("Grenades: " + survivor.grenades() + " of at most " + game.config().grenades().max());
        }).orElseGet(DebugControls::notPlaying);
    }

    public Reply boon(Player caller, Boon boon) {
        return survivor(caller).map(survivor -> {
            if (!survivor.boons().add(boon)) {
                return refused("You have " + boon.key() + " already");
            }
            game.applyHealth(caller);
            return done("Boon " + boon.key() + " granted");
        }).orElseGet(DebugControls::notPlaying);
    }

    public Reply boons(Player caller) {
        return survivor(caller).map(survivor -> {
            if (survivor.boons().size() == Boon.values().length) {
                return refused("You have every boon");
            }
            game.boonPicks().offer(caller);
            return done("Boon pick opened");
        }).orElseGet(DebugControls::notPlaying);
    }

    /** Starts {@code kind} at once if the wave could have rolled it, setting aside only the chance and the wave number. */
    public Reply event(WaveEvent.Kind kind) {
        if (!game.inWave()) {
            return refused("Events run only during a wave");
        }
        var events = game.events();
        var running = events.current();
        if (running.isPresent()) {
            return refused(running.get().key() + " is running, and a wave has one event at most");
        }
        if (kind == WaveEvent.Kind.POWER_OUTAGE && !game.powered()) {
            return refused("An outage needs the power on: /zdebug power");
        }
        if (kind == WaveEvent.Kind.TOXIC_FOG && events.openRooms() < 2) {
            return refused("Toxic fog needs a second open room to flee to: /zdebug doors");
        }
        events.force(kind);
        return done(kind.key() + " started");
    }

    public Reply situation(String key) {
        if (!game.isLobby()) {
            return refused("A situation is forced in the lobby, for the round it starts");
        }
        if (!game.config().situations().containsKey(key)) {
            return refused("No situation " + key);
        }
        situation = Optional.of(key);
        return done("The next round plays " + key);
    }

    public Reply difficulty(Difficulty forced) {
        if (!game.isLobby()) {
            return refused("A difficulty is forced in the lobby, for the round it starts");
        }
        difficulty = Optional.of(forced);
        return done("The next round plays " + forced.key() + ", whatever the vote");
    }

    private Optional<Survivor> survivor(Player caller) {
        return game.running() ? Optional.ofNullable(game.survivor(caller)) : Optional.empty();
    }

    private List<BossFight> bosses() {
        return game.enemies().abilities().bosses().fights();
    }

    private Optional<BossFight> nearestBoss(Player caller) {
        var at = caller.getLocation();
        return bosses().stream().filter(fight -> fight.mob().isValid() && fight.mob().getWorld().equals(at.getWorld()))
                .min(Comparator.comparingDouble(fight -> fight.mob().getLocation().distanceSquared(at)));
    }

    /** A few blocks along the caller's view, facing them, or where they stand if a wall or a closed room is there. */
    /** A few blocks in front of the caller, else where they stand; nowhere outside the arena's open rooms. */
    private Optional<Location> ahead(Player caller) {
        var at = caller.getLocation();
        var forward = at.getDirection().setY(0);
        if (forward.lengthSquared() > 0) {
            forward.normalize();
            var spot = at.clone().add(forward.clone().multiply(AHEAD));
            spot.setDirection(forward.multiply(-1));
            if (game.arena().enterable(spot) && spot.getBlock().isPassable() && spot.clone().add(0, 1, 0).getBlock().isPassable()) {
                return Optional.of(spot);
            }
        }
        return game.arena().enterable(at.clone().add(0, 0.5, 0)) ? Optional.of(at) : Optional.empty();
    }

    private Reply done(String text) {
        used = true;
        return new Reply(true, text);
    }

    private static Reply shown(String text) {
        return new Reply(true, text);
    }

    private static Reply refused(String text) {
        return new Reply(false, text);
    }

    private static Reply idle() {
        return refused("No run is going; /start begins one");
    }

    private static Reply notPlaying() {
        return refused("You do not play in this run");
    }

    private static Reply noBoss() {
        return refused("No boss is alive");
    }

    private static Reply noQuest() {
        return refused("Kammer 7 runs only on Silo 7");
    }
}
