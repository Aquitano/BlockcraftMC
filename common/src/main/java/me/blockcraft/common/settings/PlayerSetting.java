package me.blockcraft.common.settings;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The per-player choices the network remembers, read on both platforms. A cosmetic setting stores the
 * {@code key()} of the chosen enum constant; a toggle stores {@link #ON} or {@link #OFF} and counts as the value
 * it names here until a row says otherwise, so a player who never opened the settings menu is reachable, hears
 * sounds and sees others, while the nick toggles stay off until they are asked for. A toggle with a permission
 * belongs to the players holding it and is off for everyone else.
 */
public enum PlayerSetting {

    LANGUAGE("language"),
    TRAIL("trail"),
    GADGET("gadget"),
    PET("pet"),
    HEAD("head"),
    /** A 3D hat; it takes the head slot, so choosing one takes off the {@link #HEAD} and the other way round. */
    HAT("hat"),
    SHIRT("shirt"),
    CHAT_TAG("chat-tag"),
    KILL_EFFECT("kill-effect"),
    WIN_EFFECT("win-effect"),
    SKYWARS_KIT("skywars-kit"),
    ENDERGAMES_KIT("endergames-kit"),
    QUICKSG_KIT("quicksg-kit"),
    /** The hotbar slots of the stick, the blocks and the pickaxe in MLG Rush, as its layout menu writes them. */
    MLGRUSH_LAYOUT("mlgrush-layout"),
    /** The legacy storage key keeps existing BedWars choices when other games share the style. */
    WEAPON_STYLE("bedwars-stick"),
    BEDWARS_BED_SOUND("bedwars-bed-sound"),
    BEDWARS_KILL_SOUND("bedwars-kill-sound"),
    BEDWARS_ARROW_TRAIL("bedwars-arrow-trail"),
    /** The class a player last deployed as in Sternenfront, which their next round's first deploy screen marks. */
    STERNENFRONT_CLASS("sternenfront-class"),
    /** The lobby changelog's version the player last saw, so it opens once after each update. */
    SEEN_CHANGELOG("seen-changelog"),
    /**
     * Stored at a first join and cleared once the lobby showed the language choice and the rules, so a first session
     * that ends before them, such as one refusing the resource pack, shows them on the next.
     */
    WELCOME("welcome"),
    /** The {@code /ptime} clock in ticks, kept across servers for the players who may set their own. */
    PLAYER_TIME("player-time", null, "blockcraft.core.ptime"),
    PRIVATE_MESSAGES("private-messages", PlayerSetting.ON),
    PARTY_INVITES("party-invites", PlayerSetting.ON),
    DUEL_INVITES("duel-invites", PlayerSetting.ON),
    FRIEND_REQUESTS("friend-requests", PlayerSetting.ON),
    PLAYER_VISIBILITY("player-visibility", PlayerSetting.ON),
    SOUNDS("sounds", PlayerSetting.ON),
    MENTIONS("mentions", PlayerSetting.ON),
    EFFECTS("effects", PlayerSetting.ON),
    AUTO_RECAP("auto-recap", PlayerSetting.OFF),
    SERVER_LIST_GREETING("server-list-greeting", PlayerSetting.OFF),
    AUTO_NICK("auto-nick", PlayerSetting.OFF, "blockcraft.nick"),
    KEEP_NICK("keep-nick", PlayerSetting.OFF, "blockcraft.nick"),
    REPORT_NOTIFICATIONS("report-notifications", PlayerSetting.ON, "blockcraft.report.notify");

    public static final String ON = "on";
    public static final String OFF = "off";

    @Deprecated
    public static final PlayerSetting BEDWARS_STICK = WEAPON_STYLE;

    private final String key;
    private final String fallback;
    private final String permission;

    PlayerSetting(String key) {
        this(key, null, null);
    }

    PlayerSetting(String key, String fallback) {
        this(key, fallback, null);
    }

    PlayerSetting(String key, String fallback, String permission) {
        this.key = key;
        this.fallback = fallback;
        this.permission = permission;
    }

    /** The on/off settings, in the order the settings menu lays them out. */
    public static List<PlayerSetting> toggles() {
        return Arrays.stream(values()).filter(PlayerSetting::isToggle).toList();
    }

    public static Optional<PlayerSetting> byKey(String key) {
        return Arrays.stream(values()).filter(setting -> setting.key.equals(key)).findFirst();
    }

    public static String value(boolean enabled) {
        return enabled ? ON : OFF;
    }

    /** Whether the toggle is on for a player whose row holds {@code stored}, or has none. */
    public boolean enabled(Optional<String> stored) {
        return !OFF.equals(stored.orElse(fallback));
    }

    public String key() {
        return key;
    }

    public boolean isToggle() {
        return fallback != null;
    }

    /** The permission a player needs before this setting is theirs to choose. */
    public Optional<String> permission() {
        return Optional.ofNullable(permission);
    }
}
