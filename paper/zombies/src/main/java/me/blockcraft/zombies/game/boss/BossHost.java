package me.blockcraft.zombies.game.boss;

import me.blockcraft.common.message.Messages;
import me.blockcraft.zombies.game.EnemyKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.List;

/** What a {@link BossFight} needs from the running game. */
public interface BossHost {

    List<Player> fighters();

    boolean fighting(Player player);

    /** Whether fighters may stand at {@code at}, which keeps a charge inside the arena. */
    boolean open(Location at);

    /** Whether {@code player} fights where a boss at {@code boss} can come for them: the same room, not one beyond rock or walls. */
    boolean within(Location boss, Location player);

    void play(Mob mob, String clip);

    /** How tall {@code mob} is drawn: its model's height, or its own without one. */
    double height(Mob mob);

    /** Sends {@code count} enemies of {@code kind} in through the windows of the room {@code near} lies in, part of the running wave. */
    void summon(EnemyKind kind, int count, Location near);

    Messages messages();

    void broadcast(String key, TagResolver... tags);

    /** Text on the action bar, beside the held gun's panel. */
    void status(Player player, Component text);

    /** A short notice, such as being let go. */
    void feedback(Player player, Component text);

    /** A fighter hit a boss's weak point, which the game explains the first time. */
    void weakPointHit();
}
