package me.blockcraft.common.network;

import me.blockcraft.common.duel.DuelRules;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.settings.PlayerSetting;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static me.blockcraft.common.network.WireFormat.uuid;
import static me.blockcraft.common.network.WireFormat.write;

/** The versioned wire format of {@link ProxyMessage}: a version byte, a type byte, then the record's fields. */
public final class ProxyMessageCodec {

    public static final String CHANNEL = "blockcraft:main";

    private static final int VERSION = 1;
    private static final int MAX_BYTES = 32_766;
    private static final int MAX_COUNT = 4096;

    private static final int PLAY = 1;
    private static final int HUB = 2;
    private static final int COMMAND = 3;
    private static final int NICK = 4;
    private static final int VANISH = 5;
    private static final int AFK = 6;
    private static final int STAFF_NOTICE = 7;
    private static final int SETTING = 8;
    private static final int PACK_REQUEST = 9;
    private static final int FRIENDS_REQUEST = 10;
    private static final int FRIENDS_REPLY = 11;
    private static final int PACK = 12;
    private static final int SPECTATE = 13;
    private static final int IGNORE = 14;
    private static final int WELCOME = 15;
    private static final int ANNOUNCEMENT = 16;
    private static final int REMATCH = 17;
    private static final int NEWCOMER = 18;
    private static final int RANKED_MATCH = 19;
    private static final int DUEL_SETUP = 20;
    private static final int DUEL_INVITATION = 21;
    private static final int DUEL_MATCH = 22;
    private static final int DUEL_CANCEL = 23;
    private static final int DUEL_CANCELLED = 24;
    private static final int REPLAY_PLAY = 25;
    private static final int PROFILE_REQUEST = 26;
    private static final int PROFILE_READY = 27;
    private static final int DUEL_REQUEST = 28;
    private static final int WAKE = 29;
    private static final int ANTICHEAT_BURST = 30;

    private ProxyMessageCodec() {
    }

    /** Throws {@link IllegalArgumentException} when the message does not fit into one plugin message. */
    public static byte[] encode(ProxyMessage message) {
        var bytes = write(out -> {
            out.writeByte(VERSION);
            switch (message) {
                case ProxyMessage.DuelSetup setup -> {
                    out.writeByte(DUEL_SETUP);
                    uuid(out, setup.ticket());
                    uuid(out, setup.opponent());
                    out.writeUTF(setup.name());
                }
                case ProxyMessage.DuelRequest request -> {
                    out.writeByte(DUEL_REQUEST);
                    uuid(out, request.target());
                }
                case ProxyMessage.DuelInvitation invitation -> {
                    out.writeByte(DUEL_INVITATION);
                    uuid(out, invitation.ticket());
                    rules(out, invitation.rules());
                }
                case ProxyMessage.DuelMatch match -> {
                    out.writeByte(DUEL_MATCH);
                    uuid(out, match.ticket());
                    uuid(out, match.opponent());
                    rules(out, match.rules());
                }
                case ProxyMessage.DuelCancelled cancelled -> {
                    out.writeByte(DUEL_CANCELLED);
                    uuid(out, cancelled.ticket());
                }
                case ProxyMessage.DuelCancel cancel -> {
                    out.writeByte(DUEL_CANCEL);
                    uuid(out, cancel.ticket());
                }
                case ProxyMessage.Play play -> {
                    out.writeByte(PLAY);
                    out.writeUTF(play.group());
                }
                case ProxyMessage.Wake wake -> {
                    out.writeByte(WAKE);
                    out.writeUTF(wake.group());
                }
                case ProxyMessage.ReplayPlay replay -> {
                    out.writeByte(REPLAY_PLAY);
                    out.writeUTF(replay.group());
                    out.writeUTF(replay.game());
                }
                case ProxyMessage.ProfileRequest profile -> {
                    out.writeByte(PROFILE_REQUEST);
                    uuid(out, profile.token());
                    out.writeUTF(profile.game());
                }
                case ProxyMessage.ProfileReady profile -> {
                    out.writeByte(PROFILE_READY);
                    uuid(out, profile.token());
                    out.writeBoolean(profile.applied());
                }
                case ProxyMessage.Hub _ -> out.writeByte(HUB);
                case ProxyMessage.Command command -> {
                    out.writeByte(COMMAND);
                    out.writeUTF(command.line());
                }
                case ProxyMessage.NickChange change -> {
                    out.writeByte(NICK);
                    out.writeBoolean(change.nick().isPresent());
                    if (change.nick().isPresent()) {
                        var nick = change.nick().get();
                        out.writeUTF(nick.name());
                        out.writeUTF(nick.skinOwner());
                        out.writeUTF(nick.rankGroup());
                    }
                }
                case ProxyMessage.Vanish vanish -> {
                    out.writeByte(VANISH);
                    out.writeBoolean(vanish.vanished());
                }
                case ProxyMessage.Afk afk -> {
                    out.writeByte(AFK);
                    out.writeBoolean(afk.afk());
                }
                case ProxyMessage.StaffNotice notice -> {
                    out.writeByte(STAFF_NOTICE);
                    out.writeUTF(notice.permission());
                    out.writeUTF(notice.noticeJson());
                    if (!notice.englishJson().equals(notice.noticeJson())) out.writeUTF(notice.englishJson());
                }
                case ProxyMessage.Setting setting -> {
                    out.writeByte(SETTING);
                    out.writeUTF(setting.setting().key());
                    out.writeUTF(setting.value());
                }
                case ProxyMessage.PackRequest _ -> out.writeByte(PACK_REQUEST);
                case ProxyMessage.FriendsRequest request -> {
                    out.writeByte(FRIENDS_REQUEST);
                    uuid(out, request.id());
                    out.writeUTF(request.action().name());
                    out.writeUTF(request.name());
                }
                case ProxyMessage.FriendsReply reply -> {
                    out.writeByte(FRIENDS_REPLY);
                    uuid(out, reply.id());
                    out.writeUTF(reply.status().name());
                    out.writeInt(reply.friends().size());
                    for (var friend : reply.friends()) {
                        out.writeUTF(friend.name());
                        out.writeBoolean(friend.online());
                        out.writeUTF(friend.server());
                        out.writeBoolean(friend.watching());
                        out.writeLong(friend.days());
                    }
                    out.writeInt(reply.requests().size());
                    for (var name : reply.requests()) {
                        out.writeUTF(name);
                    }
                }
                case ProxyMessage.Pack pack -> {
                    out.writeByte(PACK);
                    out.writeUTF(pack.status().name());
                }
                case ProxyMessage.Spectate spectate -> {
                    out.writeByte(SPECTATE);
                    uuid(out, spectate.friend());
                }
                case ProxyMessage.Ignore ignore -> {
                    out.writeByte(IGNORE);
                    uuid(out, ignore.other());
                    out.writeBoolean(ignore.ignoring());
                }
                case ProxyMessage.Welcome welcome -> {
                    out.writeByte(WELCOME);
                    out.writeUTF(welcome.rulesJson());
                    if (!welcome.englishRulesJson().equals(welcome.rulesJson())) out.writeUTF(welcome.englishRulesJson());
                }
                case ProxyMessage.Announcement announcement -> {
                    out.writeByte(ANNOUNCEMENT);
                    out.writeUTF(announcement.noticeJson());
                    if (!announcement.englishJson().equals(announcement.noticeJson())) out.writeUTF(announcement.englishJson());
                }
                case ProxyMessage.Rematch rematch -> {
                    out.writeByte(REMATCH);
                    uuid(out, rematch.opponent());
                }
                case ProxyMessage.Newcomer newcomer -> {
                    out.writeByte(NEWCOMER);
                    uuid(out, newcomer.player());
                    out.writeUTF(newcomer.name());
                    out.writeInt(newcomer.seconds());
                }
                case ProxyMessage.RankedMatch match -> {
                    out.writeByte(RANKED_MATCH);
                    uuid(out, match.opponent());
                }
                case ProxyMessage.AnticheatBurst burst -> {
                    out.writeByte(ANTICHEAT_BURST);
                    out.writeUTF(burst.check());
                    out.writeInt(burst.players());
                }
            }
        });
        if (bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("Payload exceeds the plugin message limit");
        }
        return bytes;
    }

    /**
     * Empty when the payload comes from a build with another protocol version, names an unknown type, is malformed,
     * or is not a {@code kind} of message, such as a backend's message arriving on a backend.
     */
    public static <T extends ProxyMessage> Optional<T> decode(byte[] bytes, Class<T> kind) {
        if (bytes.length > MAX_BYTES) {
            return Optional.empty();
        }
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readUnsignedByte() != VERSION) {
                return Optional.empty();
            }
            var message = read(in);
            if (in.available() != 0) {
                return Optional.empty();
            }
            return Optional.of(message).filter(kind::isInstance).map(kind::cast);
        } catch (IOException | IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    private static ProxyMessage read(DataInputStream in) throws IOException {
        return switch (in.readUnsignedByte()) {
            case DUEL_SETUP -> new ProxyMessage.DuelSetup(uuid(in), uuid(in), in.readUTF());
            case DUEL_REQUEST -> new ProxyMessage.DuelRequest(uuid(in));
            case WAKE -> new ProxyMessage.Wake(in.readUTF());
            case DUEL_INVITATION -> new ProxyMessage.DuelInvitation(uuid(in), rules(in));
            case DUEL_MATCH -> new ProxyMessage.DuelMatch(uuid(in), uuid(in), rules(in));
            case DUEL_CANCELLED -> new ProxyMessage.DuelCancelled(uuid(in));
            case DUEL_CANCEL -> new ProxyMessage.DuelCancel(uuid(in));
            case PLAY -> new ProxyMessage.Play(in.readUTF());
            case REPLAY_PLAY -> new ProxyMessage.ReplayPlay(in.readUTF(), in.readUTF());
            case PROFILE_REQUEST -> new ProxyMessage.ProfileRequest(uuid(in), in.readUTF());
            case PROFILE_READY -> new ProxyMessage.ProfileReady(uuid(in), in.readBoolean());
            case HUB -> new ProxyMessage.Hub();
            case COMMAND -> new ProxyMessage.Command(in.readUTF());
            case NICK -> new ProxyMessage.NickChange(in.readBoolean()
                    ? Optional.of(new Nick(in.readUTF(), in.readUTF(), in.readUTF()))
                    : Optional.empty());
            case VANISH -> new ProxyMessage.Vanish(in.readBoolean());
            case AFK -> new ProxyMessage.Afk(in.readBoolean());
            case STAFF_NOTICE -> {
                var permission = in.readUTF();
                var german = in.readUTF();
                yield new ProxyMessage.StaffNotice(permission, german, in.available() == 0 ? german : in.readUTF());
            }
            case SETTING -> new ProxyMessage.Setting(
                    PlayerSetting.byKey(in.readUTF()).orElseThrow(() -> new IOException("Unknown setting")), in.readUTF());
            case PACK_REQUEST -> new ProxyMessage.PackRequest();
            case FRIENDS_REQUEST -> friendsRequest(in);
            case FRIENDS_REPLY -> friendsReply(in);
            case PACK -> new ProxyMessage.Pack(PackStatus.valueOf(in.readUTF()));
            case SPECTATE -> new ProxyMessage.Spectate(uuid(in));
            case IGNORE -> new ProxyMessage.Ignore(uuid(in), in.readBoolean());
            case WELCOME -> {
                var rules = in.readUTF();
                yield new ProxyMessage.Welcome(rules, in.available() == 0 ? rules : in.readUTF());
            }
            case ANNOUNCEMENT -> {
                var german = in.readUTF();
                yield new ProxyMessage.Announcement(german, in.available() == 0 ? german : in.readUTF());
            }
            case REMATCH -> new ProxyMessage.Rematch(uuid(in));
            case NEWCOMER -> new ProxyMessage.Newcomer(uuid(in), in.readUTF(), in.readInt());
            case RANKED_MATCH -> new ProxyMessage.RankedMatch(uuid(in));
            case ANTICHEAT_BURST -> new ProxyMessage.AnticheatBurst(in.readUTF(), in.readInt());
            default -> throw new IOException("Unknown message type");
        };
    }

    private static ProxyMessage.FriendsRequest friendsRequest(DataInputStream in) throws IOException {
        var request = new ProxyMessage.FriendsRequest(uuid(in), ProxyMessage.FriendsRequest.Action.valueOf(in.readUTF()), in.readUTF());
        boolean valid = request.action() == ProxyMessage.FriendsRequest.Action.LIST
                ? request.name().isEmpty()
                : request.name().matches("[A-Za-z0-9_]{3,16}");
        if (!valid) {
            throw new IOException("Invalid friend name");
        }
        return request;
    }

    private static ProxyMessage.FriendsReply friendsReply(DataInputStream in) throws IOException {
        var id = uuid(in);
        var status = ProxyMessage.FriendsReply.Status.valueOf(in.readUTF());
        var friends = new ArrayList<ProxyMessage.FriendsReply.Entry>();
        for (int count = count(in); count > 0; count--) {
            friends.add(new ProxyMessage.FriendsReply.Entry(in.readUTF(), in.readBoolean(), in.readUTF(), in.readBoolean(),
                    in.readLong()));
        }
        var requests = new ArrayList<String>();
        for (int count = count(in); count > 0; count--) {
            requests.add(in.readUTF());
        }
        return new ProxyMessage.FriendsReply(id, status, List.copyOf(friends), List.copyOf(requests));
    }

    private static void rules(DataOutputStream out, DuelRules rules) throws IOException {
        out.writeUTF(rules.mode());
        out.writeBoolean(rules.legacy());
        out.writeInt(rules.bestOf());
    }

    private static DuelRules rules(DataInputStream in) throws IOException {
        return new DuelRules(in.readUTF(), in.readBoolean(), in.readInt());
    }

    private static int count(DataInputStream in) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > MAX_COUNT) {
            throw new IOException("Invalid count");
        }
        return count;
    }
}
