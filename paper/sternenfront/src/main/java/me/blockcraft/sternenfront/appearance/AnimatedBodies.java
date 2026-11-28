package me.blockcraft.sternenfront.appearance;

import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.bone.RenderedBone;
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter;
import kr.toxicity.model.api.platform.PlatformPlayer;
import kr.toxicity.model.api.tracker.EntityTracker;
import kr.toxicity.model.api.tracker.TrackerModifier;
import kr.toxicity.model.api.tracker.TrackerUpdateAction;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Bots whose bodies BetterModel draws and animates, from the models resourcepack/RigModels.py writes, instead of a
 * {@link BodyRig}. The {@code appearance.animated-bodies} list in config.yml chooses which. BetterModel plays idle, walk
 * and death by itself. Its parts exist only as packets and a tracker has one glow for all its viewers, so each body is
 * two trackers: an outlined model for viewers who see the actor outlined as an enemy by {@link TargetOutlines.Rule}, and
 * a plain one for everyone else. A body's markings and a leader's pauldrons are bones of their own, which take the unit colour as a tint.
 */
final class AnimatedBodies implements AutoCloseable {

    private static final String OUTLINED = "_outlined";
    /** The dark red that TargetOutlines gives enemies and the outline shader reserves for them. */
    private static final int ENEMY_OUTLINE = NamedTextColor.DARK_RED.value();
    /** BetterModel counts its flash on its own tracker clock, from that clock's next frame, so it can end after ours. */
    private static final int FLASH_SLACK_TICKS = 2;
    private static final String MARKS = "_marks";
    private static final String PAULDRON = "_pauldron";

    private final Set<RigBody> bodies = EnumSet.noneOf(RigBody.class);
    private final Map<RigBody, Boolean> modelled = new EnumMap<>(RigBody.class);
    private final BiPredicate<Player, LivingEntity> outlined;
    private final int hurtTint;
    private final Logger logger;
    private final Map<UUID, Trackers> drawn = new HashMap<>();

    private static final class Trackers {
        private final LivingEntity actor;
        private final EntityTracker plain;
        private final EntityTracker outlined;
        /** Which model each viewer was last shown, so a tick changes trackers only for viewers whose outline changed. */
        private final Map<UUID, Boolean> outlinedFor = new HashMap<>();
        private Insignia insignia;
        private int calmFrom;

        Trackers(LivingEntity actor, EntityTracker plain, EntityTracker outlined, Insignia insignia) {
            this.actor = actor;
            this.plain = plain;
            this.outlined = outlined;
            update(TrackerUpdateAction.tint(insignia.colour()), AnimatedBodies::tintable);
            update(TrackerUpdateAction.togglePart(insignia.leader()), AnimatedBodies::pauldron);
            this.insignia = insignia;
        }

        /**
         * The hurt flash tints every bone and then restores the tint each had before, so a colour set during the flash
         * would come back as the red it replaced; a new colour waits for the flash to pass.
         */
        void wear(Insignia wanted, int tick) {
            if (wanted.leader() != insignia.leader()) {
                update(TrackerUpdateAction.togglePart(wanted.leader()), AnimatedBodies::pauldron);
                insignia = new Insignia(insignia.colour(), wanted.leader());
            }
            if (wanted.colour() != insignia.colour() && tick >= calmFrom) {
                update(TrackerUpdateAction.tint(wanted.colour()), AnimatedBodies::tintable);
                insignia = wanted;
            }
        }

        void showTo(Player viewer, boolean outlinedView) {
            if (Boolean.valueOf(outlinedView).equals(outlinedFor.put(viewer.getUniqueId(), outlinedView))) {
                return;
            }
            var platform = BukkitAdapter.adapt(viewer);
            toggle(outlined, platform, outlinedView);
            toggle(plain, platform, !outlinedView);
        }

        private static void toggle(EntityTracker tracker, PlatformPlayer viewer, boolean visible) {
            if (visible) {
                tracker.show(viewer);
            } else {
                tracker.hide(viewer);
            }
        }

        void shoot() {
            plain.animate("shoot", AnimationModifier.DEFAULT_WITH_PLAY_ONCE);
            outlined.animate("shoot", AnimationModifier.DEFAULT_WITH_PLAY_ONCE);
        }

        private void update(TrackerUpdateAction action, Predicate<RenderedBone> bones) {
            plain.update(action, bones);
            outlined.update(action, bones);
        }

        void close() {
            plain.close();
            outlined.close();
        }
    }

    private static boolean tintable(RenderedBone bone) {
        return bone.name().name().endsWith(MARKS) || pauldron(bone);
    }

    private static boolean pauldron(RenderedBone bone) {
        return bone.name().name().endsWith(PAULDRON);
    }

    AnimatedBodies(Collection<String> families, BiPredicate<Player, LivingEntity> outlined, int hurtTint, Logger logger) {
        for (var family : families) {
            RigBody.ofFamily(family).ifPresentOrElse(bodies::add,
                    () -> logger.severe("appearance.animated-bodies lists " + family + ", which is no body; it is ignored"));
        }
        this.outlined = outlined;
        this.hurtTint = hurtTint;
        this.logger = logger;
    }

    /**
     * BetterModel registers its models once the server has loaded, after every plugin has enabled, so a body's models
     * are looked up when it is first drawn.
     */
    boolean draws(RigBody body) {
        return bodies.contains(body) && modelled.computeIfAbsent(body, this::modelled);
    }

    private boolean modelled(RigBody body) {
        boolean modelled = BetterModel.model(body.family()).isPresent() && BetterModel.model(body.family() + OUTLINED).isPresent();
        if (!modelled) {
            logger.severe("BetterModel has no " + body.family() + " or " + body.family() + OUTLINED + " model, so that body"
                    + " in appearance.animated-bodies stays a plain rig. Generate it with resourcepack/RigModels.py and"
                    + " dev/verify/verify.py models.");
        }
        return modelled;
    }

    boolean drawing(Entity actor) {
        return drawn.containsKey(actor.getUniqueId());
    }

    void draw(LivingEntity actor, RigBody body, Insignia insignia, boolean fired, Collection<? extends Player> viewers) {
        var trackers = drawn.computeIfAbsent(actor.getUniqueId(), id -> spawn(actor, body, insignia));
        trackers.wear(insignia, actor.getServer().getCurrentTick());
        for (var viewer : viewers) {
            trackers.showTo(viewer, outlined.test(viewer, actor));
        }
        if (fired) {
            trackers.shoot();
        }
    }

    /** A viewer who left or changed worlds is decided afresh on return. */
    void forget(Player viewer) {
        drawn.values().forEach(trackers -> trackers.outlinedFor.remove(viewer.getUniqueId()));
    }

    void hurt(LivingEntity actor) {
        var trackers = drawn.get(actor.getUniqueId());
        if (trackers != null) {
            trackers.calmFrom = actor.getServer().getCurrentTick() + BodyRig.HURT_TICKS + FLASH_SLACK_TICKS;
        }
    }

    /**
     * A model's body turns with the bot's own body yaw rather than with BetterModel's guess at it, which would hold still
     * for half a second after the bot stops walking while Bots turns it round to fire.
     */
    private Trackers spawn(LivingEntity actor, RigBody body, Insignia insignia) {
        var entity = BukkitAdapter.adapt(actor);
        var plain = BetterModel.model(body.family()).orElseThrow().getOrCreate(entity);
        var glowing = BetterModel.model(body.family() + OUTLINED).orElseThrow().create(entity, TrackerModifier.DEFAULT, tracker -> {
            tracker.update(TrackerUpdateAction.glow(true));
            tracker.update(TrackerUpdateAction.glowColor(ENEMY_OUTLINE));
        });
        for (var tracker : List.of(plain, glowing)) {
            tracker.damageTintValue(hurtTint);
            tracker.bodyRotator().setValue(rotation -> rotation.setPlayerMode(true));
        }
        return new Trackers(actor, plain, glowing, insignia);
    }

    /** A dead body keeps its trackers until BetterModel has played the death animation and closed them; nothing closes those of a bot removed alive. */
    void forgetAbsent(Set<UUID> present) {
        drawn.entrySet().removeIf(entry -> {
            if (present.contains(entry.getKey())) {
                return false;
            }
            if (entry.getValue().actor.getHealth() > 0) {
                entry.getValue().close();
            }
            return true;
        });
    }

    @Override
    public void close() {
        drawn.values().forEach(Trackers::close);
        drawn.clear();
    }
}
