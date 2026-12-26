package me.blockcraft.api.presentation;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * What a shot did, in rising strength: a glyph of the pack's {@code blockcraft:ui} font around the crosshair at full or
 * half size, from {@code resourcepack/HudArt.java}, and vanilla sounds, which a client without the pack plays as well.
 */
public enum HitMarker {
    HIT('\uE23A', '\uE270', sound("entity.arrow.hit_player", 0.35f, 1.2f)),
    HEADSHOT('\uE23B', '\uE271', sound("block.note_block.pling", 0.7f, 1.6f)),
    /** A hit on a weak point, such as a boss's open core. */
    WEAK('\uE23D', '\uE273', sound("entity.player.attack.crit", 1f, 0.7f), sound("block.amethyst_block.break", 1f, 1.4f)),
    KILL('\uE23C', '\uE272', sound("entity.player.attack.strong", 0.9f, 0.8f)),
    /** The blow that wore a boss's stance out. */
    BREAK('\uE23E', '\uE274', sound("item.shield.break", 1f, 0.7f)),
    /** The finishing blow into a collapsed boss. */
    RIPOSTE('\uE23F', '\uE275', sound("block.bell.use", 0.9f, 1.2f), sound("entity.player.attack.crit", 1f, 0.5f));

    /** How large a game draws the markers: 32 pixels across, or half that for a game whose crosshair they would crowd. */
    public enum Size {
        FULL, HALF
    }

    private final char glyph;
    private final char halfGlyph;
    private final List<Sound> sounds;

    HitMarker(char glyph, char halfGlyph, Sound... sounds) {
        this.glyph = glyph;
        this.halfGlyph = halfGlyph;
        this.sounds = List.of(sounds);
    }

    /** The full-size glyph. */
    public char glyph() {
        return glyph;
    }

    /** This marker at {@code size} on the crosshair, taking no room, for a subtitle. */
    public Component centredBehind(Size size) {
        return switch (size) {
            case FULL -> UiFont.centredBehind(glyph);
            case HALF -> UiFont.centredBehindHalf(halfGlyph);
        };
    }

    /** Its sounds, on the player so they follow them, unless they turned sounds off. */
    public void play(Player player) {
        if (BlockcraftApi.get().settings().enabled(player, PlayerSetting.SOUNDS)) {
            sounds.forEach(sound -> player.playSound(sound, Sound.Emitter.self()));
        }
    }

    private static Sound sound(String key, float volume, float pitch) {
        return Sound.sound(Key.key(key), Sound.Source.PLAYER, volume, pitch);
    }
}
