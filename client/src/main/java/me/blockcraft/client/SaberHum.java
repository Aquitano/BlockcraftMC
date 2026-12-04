package me.blockcraft.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import java.util.function.ToDoubleFunction;

/**
 * The pack's saber hum looped on whatever holds a lit blade, louder and higher as the blade's tip moves faster, or as the
 * player's own blade in first person swings. It stops once the holder is gone or holds no lit blade.
 */
final class SaberHum extends AbstractTickableSoundInstance {

    private static final SoundEvent HUM = SoundEvent.createVariableRangeEvent(Identifier.parse("blockcraft:sternenfront.saber.hum"));

    private final Entity holder;
    private final ToDoubleFunction<Entity> bladeSpeed;
    private float speed;

    SaberHum(Entity holder, ToDoubleFunction<Entity> bladeSpeed) {
        super(HUM, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.holder = holder;
        this.bladeSpeed = bladeSpeed;
        looping = true;
        delay = 0;
        volume = Tuning.HUM_VOLUME;
        pitch = Tuning.HUM_PITCH;
        follow();
    }

    Entity holder() {
        return holder;
    }

    @Override
    public void tick() {
        if (holder.isRemoved() || !Glows.holdsBlade(holder)) {
            stop();
            return;
        }
        speed += (float) (bladeSpeed.applyAsDouble(holder) - speed) * Tuning.HUM_EASE;
        float share = Math.clamp(speed / Tuning.HUM_FULL_SPEED, 0, 1);
        volume = Tuning.HUM_VOLUME + Tuning.HUM_VOLUME_RISE * share;
        pitch = Tuning.HUM_PITCH + Tuning.HUM_PITCH_RISE * share;
        follow();
    }

    private void follow() {
        var at = holder.position();
        x = at.x;
        y = at.y;
        z = at.z;
    }
}
