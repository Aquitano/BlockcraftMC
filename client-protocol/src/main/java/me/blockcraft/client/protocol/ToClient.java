package me.blockcraft.client.protocol;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/** What the server tells the client mod, on {@link Channels#STATE}. */
public sealed interface ToClient {

    /**
     * Every blaster of the game by the id its item carries as {@code blockcraft:hotbar_item}, the heat rules they share
     * and how a bolt is drawn. A held item whose id is not here is no blaster, and its clicks stay the game's own.
     */
    record Arsenal(Map<String, Weapon> weapons, Heat.Rules heat, Look look) implements ToClient {

        public Arsenal {
            weapons = Map.copyOf(weapons);
        }
    }

    /**
     * One pull of the trigger fires {@code bolts} bolts {@code burstTicks} apart and heats the gun by {@code heat}; the next
     * pull waits {@code cooldownTicks}. A bolt flies {@code speed} blocks a tick for up to {@code range} blocks, or
     * arrives at once when {@code hitscan}. Each bolt turns the view up by {@code recoil} degrees, where it stays.
     */
    record Weapon(FireMode mode, int cooldownTicks, double heat, int bolts, int burstTicks, double spread, double speed,
                  double range, boolean hitscan, Handling.Factors handling, float recoil, Sight sight, Report report) {
    }

    /** At the sights the view narrows to {@code zoom} of its width, through the reticle when {@code scope}. */
    record Sight(float zoom, boolean scope) {
    }

    /** What a shot sounds like, how large its muzzle flash shows its shooter, and whether two guns take turns. */
    record Report(List<Cue> sounds, float flash, boolean alternating) {

        public Report {
            sounds = List.copyOf(sounds);
        }
    }

    /** A sound of the pack, at {@code volume}. */
    record Cue(String sound, float volume) {
    }

    /**
     * A bolt's model, {@code modelLength} blocks long as the pack draws it, shows scaled to {@code boltWidth} by
     * {@code boltLength}. Its trail is dust every {@code trailStep} blocks, of {@code ownTrailSize} behind the player's
     * own bolts and of {@code trailSize} behind everyone else's, of which only every {@code farEvery}th dot shows farther
     * off than the game draws dust. A muzzle flash lasts {@code flashTicks} and a hitscan shot's beam {@code beamTicks}.
     */
    record Look(float boltWidth, float boltLength, float modelLength, float ownTrailSize, float trailSize, float trailStep,
                int farEvery, int flashTicks, int beamTicks) {
    }

    /**
     * A fresh deployment: shots of this life scatter by {@code spreadSeed}, number on from {@code nextSequence} and fly
     * in the faction's {@code boltColour}. {@code boltModel} is the custom model data an end rod is drawn by as the bolt,
     * and {@code flashModel} the item model of the muzzle flash.
     */
    record Life(long spreadSeed, int nextSequence, String boltModel, String flashModel, int boltColour) implements ToClient {
    }

    /**
     * The gun as the server has it after the shot numbered {@code acknowledged}: its heat share, the vent left and the
     * window that catches it, and which of the shots since the last report it did not fire. When it fired a shot the
     * client did not send since then, as a vehicle's gun sharing its heat does, {@code firedElsewhereAgo} says how many
     * ticks ago.
     */
    record WeaponState(float heat, int ventTicks, Optional<Heat.Window> window, int acknowledged, List<Integer> rejected,
                       OptionalInt firedElsewhereAgo) implements ToClient {

        public WeaponState {
            rejected = List.copyOf(rejected);
        }
    }

    /**
     * A bolt the client did not draw on its own, fired by the entity with id {@code shooter}: anyone else's, or the
     * player's own from a speeder's cannon or sent back by their blade. It flies from {@code x}, {@code y}, {@code z}
     * along {@code dirX}, {@code dirY}, {@code dirZ} at {@code speed} blocks a tick for up to {@code range} blocks, or,
     * when {@code hitscan}, lies along all {@code range} blocks of its line at once. Its barrel ends {@code muzzleX},
     * {@code muzzleY}, {@code muzzleZ} off that start, where {@code flashModel} flashes {@code flash} across, or nothing
     * at 0. It shows as the pack model {@code model} in {@code colour}. Its {@code id} is negative, so the bolt's
     * {@link Stopped} never matches the sequence of a shot the client drew itself.
     */
    record Bolt(int id, int shooter, double x, double y, double z, float dirX, float dirY, float dirZ, float muzzleX,
                float muzzleY, float muzzleZ, float speed, float range, boolean hitscan, String model, int colour,
                String flashModel, float flash) implements ToClient {
    }

    /**
     * The bolt keyed {@code bolt} stopped {@code distance} blocks out along its line, at a fighter, a target, a wall or
     * the end of its range. A shot the client drew itself is keyed by its sequence, any other bolt by its {@link Bolt}'s
     * id.
     */
    record Stopped(int bolt, float distance) implements ToClient {
    }

    /**
     * A bolt met a lit blade at {@code x}, {@code y}, {@code z}, which glows in {@code colour}: the blade blocked it, or
     * sent it back when {@code parried}.
     */
    record Deflected(double x, double y, double z, int colour, boolean parried) implements ToClient {
    }

    /** A bolt or beam in {@code colour} ended on the {@code face} of a block, at {@code x}, {@code y}, {@code z} on that face. */
    record Impact(double x, double y, double z, Face face, int colour) implements ToClient {
    }

    /** The side of a block a shot hit, by the way it faces. */
    enum Face { DOWN, UP, NORTH, SOUTH, WEST, EAST }

    /**
     * This tick of the Force lightning that the player with entity id {@code caster} channels: an arc from {@code from}
     * to each of {@code to}, which shows for {@code ticks} unless the next tick's message replaces it. {@code seed} shapes
     * the arcs. An arc that struck nobody ends at a point; the caster's own mod draws that one along its own look,
     * {@code reach} blocks out or to the first block in the way.
     */
    record ForceLightning(int caster, Anchor from, List<Anchor> to, float reach, long seed, int ticks) implements ToClient {

        public ForceLightning {
            to = List.copyOf(to);
        }
    }

    /** Where an arc starts or ends: on an entity, as the viewer's mod knows it, or at a point in the world. */
    sealed interface Anchor {

        /** {@code x}, {@code y} and {@code z} blocks from where the entity with id {@code entity} stands. */
        record OnEntity(int entity, float x, float y, float z) implements Anchor {
        }

        record At(double x, double y, double z) implements Anchor {
        }
    }

    /**
     * An orbital strike's beacon marks {@code x}, {@code y}, {@code z}: a beam in {@code colour} stands {@code height}
     * blocks up from it for {@code ticks}, unless a message for the same spot replaces it.
     */
    record Beacon(double x, double y, double z, float height, int colour, int ticks) implements ToClient {
    }
}
