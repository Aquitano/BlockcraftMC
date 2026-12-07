package me.blockcraft.client;

/**
 * Every size, length, count and level the mod's bolts, blades, marks and hums are drawn with. Radii in sixteenths are
 * of the model, so they scale with it; the rest are blocks, seconds and alphas out of 255.
 */
final class Tuning {

    static final float BOLT_CORE_SIXTEENTHS = 0.45f;
    static final float BOLT_GLOW_SIXTEENTHS = 3.2f;
    static final int BOLT_CORE_ALPHA = 255;
    static final int BOLT_GLOW_ALPHA = 150;
    /** A bolt's trail is as long as it flies in this many ticks, up to the most blocks, and fades out behind it. */
    static final float BOLT_TRAIL_TICKS = 0.45f;
    static final float BOLT_TRAIL_MAX_BLOCKS = 2.5f;
    static final int BOLT_TRAIL_ALPHA = 110;
    /** The most bolts the server tells of that are drawn at once; one launched beyond it is left out. */
    static final int MAX_BOLTS = 64;

    /**
     * A line of light seen within this cosine of its own direction also shows as a round light at each end, growing to
     * full as the view comes end-on, as a shooter sees their own bolt.
     */
    static final float END_ON_COSINE = 0.8f;

    static final float BLADE_CORE_SIXTEENTHS = 0.5f;
    static final float BLADE_GLOW_SIXTEENTHS = 3.4f;
    static final int BLADE_CORE_ALPHA = 230;
    static final int BLADE_GLOW_ALPHA = 120;
    /** A blade's trail holds where it was over this long, and is brightest at the tip. */
    static final float BLADE_TRAIL_SECONDS = 0.12f;
    static final int BLADE_TRAIL_SAMPLES = 16;
    static final int BLADE_TRAIL_TIP_ALPHA = 140;
    static final int BLADE_TRAIL_BASE_ALPHA = 20;

    /** A held blade hums from base to full as its tip speeds up to this many blocks a second. */
    static final float HUM_FULL_SPEED = 8;
    static final float HUM_VOLUME = 0.3f;
    static final float HUM_VOLUME_RISE = 0.5f;
    static final float HUM_PITCH = 0.92f;
    static final float HUM_PITCH_RISE = 0.35f;
    /** How much of the way to the blade's speed the hum goes each tick. */
    static final float HUM_EASE = 0.5f;
    static final double HUM_RANGE = 24;
    static final int MAX_HUMS = 4;

    static final int IMPACT_SPARKS = 5;
    static final float MARK_RADIUS = 0.3f;
    static final float MARK_SECONDS = 1.2f;
    static final int MARK_ALPHA = 200;
    static final int MAX_MARKS = 24;

    static final int BLOCK_SPARKS = 8;
    static final int PARRY_SPARKS = 14;
    static final float BLOCK_FLASH_RADIUS = 0.5f;
    static final float PARRY_FLASH_RADIUS = 0.85f;
    static final float FLASH_SECONDS = 0.18f;
    static final int FLASH_ALPHA = 230;
    static final int MAX_FLASHES = 8;

    static final int LIGHTNING_COLOUR = 0x9466FF;
    static final int LIGHTNING_CORE_COLOUR = 0xF6F0FF;
    static final float LIGHTNING_GLOW_RADIUS = 0.13f;
    static final float LIGHTNING_CORE_RADIUS = 0.025f;
    static final int LIGHTNING_GLOW_ALPHA = 160;
    static final int LIGHTNING_CORE_ALPHA = 255;
    /** How far each midpoint of an arc may stray sideways, as a share of its segment. */
    static final float LIGHTNING_ROUGHNESS = 0.22f;
    static final int LIGHTNING_RESHAPE_TICKS = 2;
    /** A fork is this long in blocks, at most a share of its arc. */
    static final float LIGHTNING_FORK_MIN_BLOCKS = 0.5f;
    static final float LIGHTNING_FORK_MAX_BLOCKS = 1.2f;
    /** A fork's width as a share of its arc's. */
    static final float LIGHTNING_FORK_WIDTH = 0.6f;
    /** Each shape flashes at a brightness between this and full. */
    static final float LIGHTNING_DIMMEST = 0.55f;
    static final float LIGHTNING_END_RADIUS = 0.35f;
    static final float LIGHTNING_HAND_RADIUS = 0.2f;
    static final int LIGHTNING_END_ALPHA = 150;
    /** A line of lightning is full width from this many blocks from the eye, and thins to this share of it at the eye. */
    static final float LIGHTNING_FULL_WIDTH_BLOCKS = 3;
    static final float LIGHTNING_NEAREST_WIDTH = 0.15f;
    static final int MAX_LIGHTNING_CASTS = 8;
    static final int MAX_LIGHTNING_ARCS = 8;
    /** Where the player's own casting hand shows in first person: blocks ahead of, left of and below the eye. */
    static final float CAST_HAND_FORWARD = 0.5f;
    static final float CAST_HAND_LEFT = 0.3f;
    static final float CAST_HAND_DROP = 0.28f;

    static final float BEACON_GLOW_RADIUS = 0.45f;
    static final float BEACON_CORE_RADIUS = 0.08f;
    static final float BEACON_GROUND_RADIUS = 1.1f;
    static final int BEACON_GLOW_ALPHA = 170;
    static final int BEACON_CORE_ALPHA = 220;
    /** A beam's light dips by this share and back over each pulse. */
    static final float BEACON_PULSE_DEPTH = 0.35f;
    static final float BEACON_PULSE_SECONDS = 0.8f;
    static final int MAX_BEACONS = 4;

    private Tuning() {
    }
}
