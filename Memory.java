package dev.understudy.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** The one creature's persistent state. The entity in the world is only its body. */
public final class Memory {
    private static final int FORMAT = 1;
    /** NBT strings top out at 65535 bytes, so the blob is stored in pieces. */
    private static final int CHUNK = 30000;

    public final Map<UUID, Profile> profiles = new LinkedHashMap<>();
    public final Map<String, Integer> woundsByType = new LinkedHashMap<>();
    public UUID subject, body;
    public Mind.Stage stage = Mind.Stage.UNSEEN;
    public float health = -1;             // -1 = never had a body
    public boolean dead;
    public int tallies, booksLeft, stageOfLastBook = -1;
    public long lastEvidence, lastBook, subjectLastOnline, diedAt;

    public Profile profile(UUID id) {
        return profiles.computeIfAbsent(id, k -> new Profile());
    }

    public List<String> save() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(bytes))) {
                o.writeInt(FORMAT);
                writeId(o, subject);
                writeId(o, body);
                o.writeInt(stage.ordinal());
                o.writeFloat(health);
                o.writeBoolean(dead);
                o.writeInt(tallies);
                o.writeInt(booksLeft);
                o.writeInt(stageOfLastBook);
                o.writeLong(lastEvidence);
                o.writeLong(lastBook);
                o.writeLong(subjectLastOnline);
                o.writeLong(diedAt);
                o.writeInt(woundsByType.size());
                for (var e : woundsByType.entrySet()) {
                    o.writeUTF(e.getKey());
                    o.writeInt(e.getValue());
                }
                o.writeInt(profiles.size());
                for (var e : profiles.entrySet()) {
                    writeId(o, e.getKey());
                    e.getValue().write(o);
                }
            }
            String all = Base64.getEncoder().encodeToString(bytes.toByteArray());
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < all.length(); i += CHUNK) parts.add(all.substring(i, Math.min(all.length(), i + CHUNK)));
            return parts;
        } catch (IOException e) {
            throw new IllegalStateException("could not encode creature memory", e);
        }
    }

    public static Memory load(List<String> parts) {
        Memory m = new Memory();
        if (parts.isEmpty()) return m;
        try (DataInputStream i = new DataInputStream(new GZIPInputStream(
                new ByteArrayInputStream(Base64.getDecoder().decode(String.join("", parts)))))) {
            if (i.readInt() != FORMAT) throw new IOException("unknown format");
            m.subject = readId(i);
            m.body = readId(i);
            m.stage = Mind.Stage.values()[i.readInt()];
            m.health = i.readFloat();
            m.dead = i.readBoolean();
            m.tallies = i.readInt();
            m.booksLeft = i.readInt();
            m.stageOfLastBook = i.readInt();
            m.lastEvidence = i.readLong();
            m.lastBook = i.readLong();
            m.subjectLastOnline = i.readLong();
            m.diedAt = i.readLong();
            for (int n = i.readInt(); n > 0; n--) m.woundsByType.put(i.readUTF(), i.readInt());
            for (int n = i.readInt(); n > 0; n--) m.profiles.put(readId(i), Profile.read(i));
            return m;
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("creature memory is corrupt", e);
        }
    }

    private static void writeId(DataOutputStream o, UUID id) throws IOException {
        o.writeBoolean(id != null);
        if (id != null) {
            o.writeLong(id.getMostSignificantBits());
            o.writeLong(id.getLeastSignificantBits());
        }
    }

    private static UUID readId(DataInputStream i) throws IOException {
        return i.readBoolean() ? new UUID(i.readLong(), i.readLong()) : null;
    }
}
