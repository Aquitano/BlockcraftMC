package me.blockcraft.system.listener;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.common.moderation.FreezeRepository;
import org.slf4j.Logger;

import java.time.Duration;

/**
 * Keeps a frozen player on their server. The proxy's own switches (/hub, /play, JoinMe, party and friend jumps) never
 * pass the backend's command filter, so they are refused here. A player without a server yet, such as a login or one
 * redirected after a kick, is let through.
 */
public final class FreezeSwitchListener {

    private final FreezeRepository frozen;
    private final CommandSupport support;
    private final Duration readLimit;
    private final Logger logger;

    /** {@code readLimit} bounds the check, since the switch's seat and request wait on this event until it ends. */
    public FreezeSwitchListener(FreezeRepository frozen, CommandSupport support, Duration readLimit, Logger logger) {
        this.frozen = frozen;
        this.readLimit = readLimit;
        this.support = support;
        this.logger = logger;
    }

    @Subscribe
    public EventTask onPreConnect(ServerPreConnectEvent event) {
        var player = event.getPlayer();
        if (player.getCurrentServer().isEmpty()) {
            return null;
        }
        return EventTask.async(() -> {
            try {
                if (frozen.issuer(player.getUniqueId(), readLimit).isPresent()) {
                    event.setResult(ServerPreConnectEvent.ServerResult.denied());
                    player.sendMessage(support.messages(player).get("freeze.switch-denied"));
                }
            } catch (DatabaseException e) {
                logger.warn("Could not check whether {} is frozen before a server switch", player.getUsername(), e);
            }
        });
    }
}
