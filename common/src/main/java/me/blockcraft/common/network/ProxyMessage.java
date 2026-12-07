package me.blockcraft.common.network;

import me.blockcraft.common.duel.DuelRules;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.settings.PlayerSetting;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What travels on {@link ProxyMessageCodec#CHANNEL}. Every message concerns the player it travelled with: a backend
 * asks the proxy to move them, run a command as them, learn what they look like to others or what they chose, or
 * deliver a notice on their behalf. The proxy speaks first only to answer, to say whether the client wears the
 * network's resource pack, to name the friend the player came to watch, to say whom the player just ignored, to pass
 * on a setting the player changed through a proxy command, to welcome a player who is new to the network and to tell
 * a server that greetings for such a newcomer count, which travels with whichever player is on that server.
 */
public sealed interface ProxyMessage {

    /** The player struck {@code target} with the lobby's challenge sword: a challenge, or the answer to theirs. */
    record DuelRequest(UUID target) implements ToProxy { }
    /** Opens the challenge rules on the challenger's lobby. */
    record DuelSetup(UUID ticket, UUID opponent, String name) implements ToBackend { }
    record DuelInvitation(UUID ticket, DuelRules rules) implements ToProxy { }
    /** Sent to each duellist as they reach the private Duell server, which starts once both are there. */
    record DuelMatch(UUID ticket, UUID opponent, DuelRules rules) implements ToBackend { }
    record DuelCancelled(UUID ticket) implements ToBackend { }
    record DuelCancel(UUID ticket) implements ToProxy { }

    sealed interface ToProxy extends ProxyMessage {
    }

    sealed interface ToBackend extends ProxyMessage {
    }

    record Play(String group) implements ToProxy {
    }

    /** The player walked up to the group's game in the lobby: start its server if it sleeps, so it is up sooner. */
    record Wake(String group) implements ToProxy {
    }

    record ReplayPlay(String group, String game) implements ToProxy {
    }

    record ProfileRequest(UUID token, String game) implements ToProxy { }
    record ProfileReady(UUID token, boolean applied) implements ToBackend { }

    record Hub() implements ToProxy {
    }

    /** Runs on the proxy with the player's own permissions; the line carries no leading slash. */
    record Command(String line) implements ToProxy {
    }

    /** Empty once the nick comes off. */
    record NickChange(Optional<Nick> nick) implements ToProxy {
    }

    record Vanish(boolean vanished) implements ToProxy {
    }

    record Afk(boolean afk) implements ToProxy {
    }

    /** The notice is a JSON component, because {@code common} carries no component serializer. */
    record StaffNotice(String permission, String noticeJson, String englishJson) implements ToProxy {
        public StaffNotice(String permission, String noticeJson) {
            this(permission, noticeJson, noticeJson);
        }
    }

    /** A line for every player on a lobby, such as the first find of a secret; JSON like a staff notice. */
    record Announcement(String noticeJson, String englishJson) implements ToProxy {
        public Announcement(String noticeJson) {
            this(noticeJson, noticeJson);
        }
    }

    /** The player and the opponent beside them both asked for another round; the proxy seats the two together. */
    record Rematch(UUID opponent) implements ToProxy {
    }

    /** A Grim check flagged this many distinct players on the sending server within its window. */
    record AnticheatBurst(String check, int players) implements ToProxy {
    }

    record Setting(PlayerSetting setting, String value) implements ToProxy, ToBackend {
    }

    record PackRequest() implements ToProxy {
    }

    record FriendsRequest(UUID id, Action action, String name) implements ToProxy {
        public enum Action { LIST, ADD, ACCEPT, DENY }
    }

    record FriendsReply(UUID id, Status status, List<Entry> friends, List<String> requests) implements ToBackend {
        public enum Status { OK, FAILED, FORBIDDEN }

        /** One line of the friend list, as both {@code /friend list} and the lobby's menu show it. */
        public record Entry(String name, boolean online, String server, boolean watching, long days) {
        }
    }

    record Pack(PackStatus status) implements ToBackend {
    }

    /**
     * Sent when a player arrives on a server whose round is already running, because only the proxy knows that the
     * jump was meant as a watch.
     */
    record Spectate(UUID friend) implements ToBackend {
    }

    record Ignore(UUID other, boolean ignoring) implements ToBackend {
    }

    /**
     * Sent once, when a player's first join of the network reaches a lobby, because the backends' worlds forget
     * every player on restart. The player chooses a language on the lobby, so both versions of the rules travel along.
     */
    record Welcome(String rulesJson, String englishRulesJson) implements ToBackend {
        public Welcome(String rulesJson) {
            this(rulesJson, rulesJson);
        }

        public String rulesJson(Language language) {
            return language == Language.ENGLISH ? englishRulesJson : rulesJson;
        }
    }

    /** Someone joined the network for the first time; greetings written on this server count for them for {@code seconds}. */
    record Newcomer(UUID player, String name, int seconds) implements ToBackend {
    }

    /** The ranked queue paired the player with {@code opponent}, and both reached this server: their series is rated. */
    record RankedMatch(UUID opponent) implements ToBackend {
    }
}
