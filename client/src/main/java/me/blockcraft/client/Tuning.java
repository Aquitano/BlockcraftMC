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

    private Tuning() {
    }
}
