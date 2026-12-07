package me.blockcraft.api.presentation;

import me.blockcraft.api.BlockcraftApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Hit markers for a game whose crosshair shows nothing else, at the size it picks. The glyph shares the title with
 * other notices through {@code Notifications.markerNow}, and a client without the pack only hears the marker, since it
 * would draw the glyph as a box. A game that draws more around its crosshair keeps a {@link Track} for each player
 * instead.
 */
public final class HitMarkers {

    /**
     * One player's marker. It shows for its window unless a stronger one still does, and within one tick only a stronger
     * one sounds again, so the pellets of one shot or the targets of one flame ring once.
     */
    public static final class Track {
        private HitMarker marker = HitMarker.HIT;
        private long until;
        private HitMarker shown;
        private long shownUntil;
        private HitMarker sounded = HitMarker.HIT;
        private long soundedAt = Long.MIN_VALUE;

        /** Marks {@code next} for {@code ticks} from {@code tick}, unless a stronger one shows; whether its sound plays. */
        public boolean hit(HitMarker next, long tick, int ticks) {
            if (tick >= until || next.compareTo(marker) >= 0) {
                marker = next;
                until = tick + ticks;
            }
            boolean sounds = soundedAt != tick || next.compareTo(sounded) > 0;
            if (sounds) {
                soundedAt = tick;
                sounded = next;
            }
            return sounds;
        }

        /** The marker showing at {@code tick} if it is new or renewed since it was last taken, to be drawn again. */
        public Optional<HitMarker> take(long tick) {
            if (tick >= until || marker == shown && until == shownUntil) {
                return Optional.empty();
            }
            shown = marker;
            shownUntil = until;
            return Optional.of(marker);
        }

        public Optional<HitMarker> showing(long tick) {
            return tick < until ? Optional.of(marker) : Optional.empty();
        }

        public long ticksLeft(long tick) {
            return Math.max(0, until - tick);
        }
    }

    private final int ticks;
    private final HitMarker.Size size;
    private final Map<UUID, Track> players = new HashMap<>();

    /** Each marker shows at {@code size} for {@code ticks}, renewed by every hit as strong. */
    public HitMarkers(int ticks, HitMarker.Size size) {
        this.ticks = ticks;
        this.size = size;
    }

    public void hit(Player player, HitMarker marker) {
        long tick = Integer.toUnsignedLong(Bukkit.getCurrentTick());
        var track = players.computeIfAbsent(player.getUniqueId(), ignored -> new Track());
        if (track.hit(marker, tick, ticks)) {
            marker.play(player);
        }
        var api = BlockcraftApi.get();
        if (api.resourcePack().applied(player)) {
            track.take(tick).ifPresent(shown ->
                    api.notifications().markerNow(player, shown.centredBehind(size), track.ticksLeft(tick)));
        }
    }

    public void forget(Player player) {
        players.remove(player.getUniqueId());
    }

    public void clear() {
        players.clear();
    }
}
