package me.blockcraft.zombies.game.boss;

import me.blockcraft.common.message.Messages;
import me.blockcraft.zombies.game.EnemyKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Supplier;

/** What a {@link BossFight} needs from the running game. */
public interface BossHost {

    /** What a fighter's blow did to a boss beyond its damage. */
    enum Impact { WEAK_POINT, BREAK, RIPOSTE }

    List<Player> fighters();

    boolean fighting(Player player);

    /** How many fighters the run sizes its enemies for. */
    int teamSize();

    /** Whether fighters may stand at {@code at}, which keeps a charge inside the arena. */
    boolean open(Location at);

    /** Whether {@code player} fights where {@code boss} can come for them: its own room, not one beyond rock or walls. */
    boolean within(Mob boss, Location player);

    /** Walks {@code boss} towards {@code goal}, through the doors on the way, without biting whoever stands there. */
    void walk(Mob boss, Location goal, double speed);

    /** Plays one of the rig's clips once at {@code speed} times its pace; a plain mob plays nothing. */
    void play(Mob mob, String clip, double speed);

    /** Loops one of the rig's clips, easing in over {@code lerp} ticks, until another replaces it or {@link #stop} ends it. */
    void loop(Mob mob, String clip, int lerp);

    void stop(Mob mob, String clip);

    /** How tall {@code mob} is drawn: its model's height, or its own without one. */
    double height(Mob mob);

    /** Sends {@code count} enemies of {@code kind} in through the windows of the room {@code near} lies in, part of the running wave. */
    void summon(EnemyKind kind, int count, Location near);

    /** Puts {@code count} enemies of {@code kind} at {@code at}, inside and hunting, part of the running wave. */
    void summonAt(EnemyKind kind, int count, Location at);

    /** Whether {@code player} started a reload within the last {@code ticks}. */
    boolean reloading(Player player, int ticks);

    /** Gives {@code player} back {@code share} of their full health. */
    void heal(Player player, double share);

    Messages messages();

    void broadcast(String key, TagResolver... tags);

    /** A title for everyone from {@code key}{@code .title} and {@code .subtitle}, and {@code .announce} in chat. */
    void announce(String key);

    /** Text on the action bar, beside the held gun's panel. */
    void status(Player player, Component text);

    /** A short notice, such as being let go. */
    void feedback(Player player, Component text);

    /**
     * {@code shooter}'s blow struck {@code boss}'s open core, wore its stance out as it collapses, or was the riposte:
     * the one place each such blow reaches, to be marked for the shooter.
     */
    void impact(Mob boss, Player shooter, Impact impact);

    /** Something about bosses happened that the game explains in chat with {@code key}, the first time in a run. */
    void hint(String key);

    /** A line on what a boss chose and why, for whoever traces bosses with /zdebug; built only when someone does. */
    void trace(Supplier<String> line);
}
