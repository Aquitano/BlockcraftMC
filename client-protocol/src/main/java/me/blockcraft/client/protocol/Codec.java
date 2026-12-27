package me.blockcraft.client.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The bytes on the two channels. Decoding takes nothing on trust: input that is too long, cut short, followed by more
 * bytes or of an unknown kind decodes to nothing, and nothing it reads throws past this class.
 */
public final class Codec {

    public static final int MAX_INPUT_BYTES = 32;
    public static final int MAX_STATE_BYTES = 32_768;
    private static final int MAX_LIST = 64;
    private static final int MAX_TEXT = 256;
    /** Past the world border, which no point in a world lies beyond. */
    private static final double MAX_COORDINATE = 30_000_000;
    /** Further from an entity than any of its parts. */
    private static final float MAX_OFFSET = 64;
    /** Longer than any beam or arc the server draws, and as far as any reach. */
    private static final float MAX_LENGTH = 512;

    private Codec() {
    }

    public static byte[] encode(ToServer message) {
        return write(out -> {
            switch (message) {
                case ToServer.Hello() -> out.writeByte(0);
                case ToServer.Aim(boolean raised) -> {
                    out.writeByte(1);
                    out.writeBoolean(raised);
                }
                case ToServer.Trigger(boolean down) -> {
                    out.writeByte(2);
                    out.writeBoolean(down);
                }
                case ToServer.Shot(int sequence, boolean followUp, float yaw, float pitch) -> {
                    out.writeByte(3);
                    out.writeInt(sequence);
                    out.writeBoolean(followUp);
                    out.writeFloat(yaw);
                    out.writeFloat(pitch);
                }
            }
        });
    }

    public static Optional<ToServer> decodeToServer(byte[] bytes) {
        return read(bytes, MAX_INPUT_BYTES, in -> switch (in.readUnsignedByte()) {
            case 0 -> new ToServer.Hello();
            case 1 -> new ToServer.Aim(in.readBoolean());
            case 2 -> new ToServer.Trigger(in.readBoolean());
            case 3 -> new ToServer.Shot(in.readInt(), in.readBoolean(), in.readFloat(), in.readFloat());
            default -> throw new Malformed();
        });
    }

    public static byte[] encode(ToClient message) {
        return write(out -> {
            switch (message) {
                case ToClient.Arsenal(Map<String, ToClient.Weapon> weapons, Heat.Rules heat, ToClient.Look look) -> {
                    out.writeByte(0);
                    writeList(out, List.copyOf(weapons.entrySet()), entry -> {
                        writeText(out, entry.getKey());
                        writeWeapon(out, entry.getValue());
                    });
                    out.writeInt(heat.coolDelayTicks());
                    out.writeDouble(heat.coolPerTick());
                    out.writeInt(heat.ventTicks());
                    out.writeDouble(heat.windowShare());
                    out.writeDouble(heat.missPenaltyShare());
                    out.writeFloat(look.boltWidth());
                    out.writeFloat(look.boltLength());
                    out.writeFloat(look.modelLength());
                    out.writeFloat(look.ownTrailSize());
                    out.writeFloat(look.trailSize());
                    out.writeFloat(look.trailStep());
                    out.writeInt(look.farEvery());
                    out.writeInt(look.flashTicks());
                    out.writeInt(look.beamTicks());
                }
                case ToClient.Life(long spreadSeed, int nextSequence, String boltModel, String flashModel, int boltColour) -> {
                    out.writeByte(1);
                    out.writeLong(spreadSeed);
                    out.writeInt(nextSequence);
                    writeText(out, boltModel);
                    writeText(out, flashModel);
                    out.writeInt(boltColour);
                }
                case ToClient.WeaponState(float heat, int ventTicks, Optional<Heat.Window> window, int acknowledged,
                                          List<Integer> rejected, OptionalInt firedElsewhereAgo) -> {
                    out.writeByte(2);
                    out.writeFloat(heat);
                    out.writeInt(ventTicks);
                    out.writeBoolean(window.isPresent());
                    if (window.isPresent()) {
                        out.writeByte(window.get().low());
                        out.writeByte(window.get().high());
                    }
                    out.writeInt(acknowledged);
                    writeList(out, rejected, out::writeInt);
                    out.writeBoolean(firedElsewhereAgo.isPresent());
                    if (firedElsewhereAgo.isPresent()) {
                        out.writeInt(firedElsewhereAgo.getAsInt());
                    }
                }
                case ToClient.Stopped(int bolt, float distance) -> {
                    out.writeByte(3);
                    out.writeInt(bolt);
                    out.writeFloat(distance);
                }
                case ToClient.Deflected(double x, double y, double z, int colour, boolean parried) -> {
                    out.writeByte(4);
                    out.writeDouble(x);
                    out.writeDouble(y);
                    out.writeDouble(z);
                    out.writeInt(colour);
                    out.writeBoolean(parried);
                }
                case ToClient.Impact(double x, double y, double z, ToClient.Face face, int colour) -> {
                    out.writeByte(5);
                    out.writeDouble(x);
                    out.writeDouble(y);
                    out.writeDouble(z);
                    out.writeByte(face.ordinal());
                    out.writeInt(colour);
                }
                case ToClient.ForceLightning(int caster, ToClient.Anchor from, List<ToClient.Anchor> to, float reach, long seed,
                                             int ticks) -> {
                    out.writeByte(6);
                    out.writeInt(caster);
                    writeAnchor(out, from);
                    writeList(out, to, anchor -> writeAnchor(out, anchor));
                    out.writeFloat(reach);
                    out.writeLong(seed);
                    out.writeInt(ticks);
                }
                case ToClient.Beacon(double x, double y, double z, float height, int colour, int ticks) -> {
                    out.writeByte(7);
                    out.writeDouble(x);
                    out.writeDouble(y);
                    out.writeDouble(z);
                    out.writeFloat(height);
                    out.writeInt(colour);
                    out.writeInt(ticks);
                }
                case ToClient.Bolt bolt -> {
                    out.writeByte(8);
                    out.writeInt(bolt.id());
                    out.writeInt(bolt.shooter());
                    out.writeDouble(bolt.x());
                    out.writeDouble(bolt.y());
                    out.writeDouble(bolt.z());
                    out.writeFloat(bolt.dirX());
                    out.writeFloat(bolt.dirY());
                    out.writeFloat(bolt.dirZ());
                    out.writeFloat(bolt.muzzleX());
                    out.writeFloat(bolt.muzzleY());
                    out.writeFloat(bolt.muzzleZ());
                    out.writeFloat(bolt.speed());
                    out.writeFloat(bolt.range());
                    out.writeBoolean(bolt.hitscan());
                    writeText(out, bolt.model());
                    out.writeInt(bolt.colour());
                    writeText(out, bolt.flashModel());
                    out.writeFloat(bolt.flash());
                }
            }
        });
    }

    public static Optional<ToClient> decodeToClient(byte[] bytes) {
        return read(bytes, MAX_STATE_BYTES, in -> switch (in.readUnsignedByte()) {
            case 0 -> {
                var weapons = new LinkedHashMap<String, ToClient.Weapon>();
                for (var entry : readList(in, () -> Map.entry(readText(in), readWeapon(in)))) {
                    weapons.put(entry.getKey(), entry.getValue());
                }
                var heat = new Heat.Rules(in.readInt(), in.readDouble(), in.readInt(), in.readDouble(), in.readDouble());
                var look = new ToClient.Look(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
                        in.readFloat(), in.readInt(), in.readInt(), in.readInt());
                yield new ToClient.Arsenal(weapons, heat, look);
            }
            case 1 -> new ToClient.Life(in.readLong(), in.readInt(), readText(in), readText(in), in.readInt());
            case 2 -> {
                float heat = in.readFloat();
                int ventTicks = in.readInt();
                var window = in.readBoolean() ? Optional.of(new Heat.Window(in.readUnsignedByte(), in.readUnsignedByte()))
                        : Optional.<Heat.Window>empty();
                int acknowledged = in.readInt();
                var rejected = readList(in, in::readInt);
                yield new ToClient.WeaponState(heat, ventTicks, window, acknowledged, rejected,
                        in.readBoolean() ? OptionalInt.of(in.readInt()) : OptionalInt.empty());
            }
            case 3 -> new ToClient.Stopped(in.readInt(), in.readFloat());
            case 4 -> new ToClient.Deflected(readCoordinate(in), readCoordinate(in), readCoordinate(in), in.readInt(), in.readBoolean());
            case 5 -> new ToClient.Impact(readCoordinate(in), readCoordinate(in), readCoordinate(in), readFace(in), in.readInt());
            case 6 -> new ToClient.ForceLightning(in.readInt(), readAnchor(in), readList(in, () -> readAnchor(in)),
                    readBounded(in, MAX_LENGTH), in.readLong(), in.readInt());
            case 7 -> new ToClient.Beacon(readCoordinate(in), readCoordinate(in), readCoordinate(in), readBounded(in, MAX_LENGTH),
                    in.readInt(), in.readInt());
            case 8 -> {
                int id = in.readInt();
                if (id >= 0) {
                    throw new Malformed();
                }
                var bolt = new ToClient.Bolt(id, in.readInt(), readCoordinate(in), readCoordinate(in), readCoordinate(in),
                        readBounded(in, 1), readBounded(in, 1), readBounded(in, 1),
                        readBounded(in, MAX_OFFSET), readBounded(in, MAX_OFFSET), readBounded(in, MAX_OFFSET),
                        readBounded(in, MAX_LENGTH), readBounded(in, MAX_LENGTH), in.readBoolean(), readText(in), in.readInt(),
                        readText(in), readBounded(in, MAX_OFFSET));
                float direction = bolt.dirX() * bolt.dirX() + bolt.dirY() * bolt.dirY() + bolt.dirZ() * bolt.dirZ();
                if (direction < 1e-6f || bolt.speed() <= 0 || bolt.range() < 0 || bolt.flash() < 0) {
                    throw new Malformed();
                }
                yield bolt;
            }
            default -> throw new Malformed();
        });
    }

    private static void writeAnchor(DataOutputStream out, ToClient.Anchor anchor) throws IOException {
        switch (anchor) {
            case ToClient.Anchor.OnEntity(int entity, float x, float y, float z) -> {
                out.writeByte(0);
                out.writeInt(entity);
                out.writeFloat(x);
                out.writeFloat(y);
                out.writeFloat(z);
            }
            case ToClient.Anchor.At(double x, double y, double z) -> {
                out.writeByte(1);
                out.writeDouble(x);
                out.writeDouble(y);
                out.writeDouble(z);
            }
        }
    }

    private static ToClient.Anchor readAnchor(DataInputStream in) throws IOException {
        return switch (in.readUnsignedByte()) {
            case 0 -> new ToClient.Anchor.OnEntity(in.readInt(), readBounded(in, MAX_OFFSET), readBounded(in, MAX_OFFSET),
                    readBounded(in, MAX_OFFSET));
            case 1 -> new ToClient.Anchor.At(readCoordinate(in), readCoordinate(in), readCoordinate(in));
            default -> throw new Malformed();
        };
    }

    private static float readBounded(DataInputStream in, float bound) throws IOException {
        float value = in.readFloat();
        if (!Float.isFinite(value) || Math.abs(value) > bound) {
            throw new Malformed();
        }
        return value;
    }

    private static void writeWeapon(DataOutputStream out, ToClient.Weapon weapon) throws IOException {
        out.writeByte(weapon.mode().ordinal());
        out.writeInt(weapon.cooldownTicks());
        out.writeDouble(weapon.heat());
        out.writeInt(weapon.bolts());
        out.writeInt(weapon.burstTicks());
        out.writeDouble(weapon.spread());
        out.writeDouble(weapon.speed());
        out.writeDouble(weapon.range());
        out.writeBoolean(weapon.hitscan());
        var handling = weapon.handling();
        out.writeDouble(handling.moving());
        out.writeDouble(handling.aiming());
        out.writeDouble(handling.airborne());
        out.writeDouble(handling.hot());
        out.writeInt(handling.settleTicks());
        out.writeInt(handling.sprintRecoveryTicks());
        out.writeFloat(weapon.recoil());
        out.writeFloat(weapon.sight().zoom());
        out.writeBoolean(weapon.sight().scope());
        writeList(out, weapon.report().sounds(), cue -> {
            writeText(out, cue.sound());
            out.writeFloat(cue.volume());
        });
        out.writeFloat(weapon.report().flash());
        out.writeBoolean(weapon.report().alternating());
    }

    private static ToClient.Weapon readWeapon(DataInputStream in) throws IOException {
        int mode = in.readUnsignedByte();
        if (mode >= FireMode.values().length) {
            throw new Malformed();
        }
        return new ToClient.Weapon(FireMode.values()[mode], in.readInt(), in.readDouble(), in.readInt(), in.readInt(),
                in.readDouble(), in.readDouble(), in.readDouble(), in.readBoolean(),
                new Handling.Factors(in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble(), in.readInt(), in.readInt()),
                in.readFloat(),
                new ToClient.Sight(in.readFloat(), in.readBoolean()),
                new ToClient.Report(readList(in, () -> new ToClient.Cue(readText(in), in.readFloat())), in.readFloat(), in.readBoolean()));
    }

    private static double readCoordinate(DataInputStream in) throws IOException {
        double coordinate = in.readDouble();
        if (!Double.isFinite(coordinate) || Math.abs(coordinate) > MAX_COORDINATE) {
            throw new Malformed();
        }
        return coordinate;
    }

    private static ToClient.Face readFace(DataInputStream in) throws IOException {
        int face = in.readUnsignedByte();
        if (face >= ToClient.Face.values().length) {
            throw new Malformed();
        }
        return ToClient.Face.values()[face];
    }

    /** Thrown inside a read only, which turns it into an empty result. */
    private static final class Malformed extends IOException {

        private static final long serialVersionUID = 1L;
    }

    private interface Body {
        void write(DataOutputStream out) throws IOException;
    }

    private interface Reader<T> {
        T read(DataInputStream in) throws IOException;
    }

    private interface Element<T> {
        T read() throws IOException;
    }

    private interface ElementWriter<T> {
        void write(T element) throws IOException;
    }

    private static byte[] write(Body body) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            body.write(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static <T> Optional<T> read(byte[] bytes, int maxBytes, Reader<T> body) {
        if (bytes.length == 0 || bytes.length > maxBytes) {
            return Optional.empty();
        }
        var stream = new ByteArrayInputStream(bytes);
        try (var in = new DataInputStream(stream)) {
            T value = body.read(in);
            return stream.available() == 0 ? Optional.of(value) : Optional.empty();
        } catch (IOException | RuntimeException malformed) {
            return Optional.empty();
        }
    }

    private static void writeText(DataOutputStream out, String text) throws IOException {
        if (text.length() > MAX_TEXT) {
            throw new IllegalArgumentException("Text longer than " + MAX_TEXT + " characters: " + text);
        }
        out.writeUTF(text);
    }

    private static String readText(DataInputStream in) throws IOException {
        var text = in.readUTF();
        if (text.length() > MAX_TEXT) {
            throw new Malformed();
        }
        return text;
    }

    private static <T> void writeList(DataOutputStream out, List<T> elements, ElementWriter<T> element) throws IOException {
        if (elements.size() > MAX_LIST) {
            throw new IllegalArgumentException("List longer than " + MAX_LIST + ": " + elements.size());
        }
        out.writeByte(elements.size());
        for (var each : elements) {
            element.write(each);
        }
    }

    private static <T> List<T> readList(DataInputStream in, Element<T> element) throws IOException {
        int size = in.readUnsignedByte();
        if (size > MAX_LIST) {
            throw new Malformed();
        }
        var elements = new ArrayList<T>(size);
        for (int i = 0; i < size; i++) {
            elements.add(element.read());
        }
        return elements;
    }
}
