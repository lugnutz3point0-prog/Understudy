package dev.understudy.core;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything the Understudy has actually seen one player do. No Minecraft imports. */
public final class Profile {
    static final int FORMAT = 1;
    static final int MAX_CELLS = 400;
    static final int MAX_EVENTS = 80;
    static final int MAX_TALLY_KEYS = 120;
    public static final int CELL_SIZE = 16;
    public static final int TICKS_PER_DAY = 24000;

    public record Pos(String dim, int x, int y, int z) {
        public double distSq(Pos o) {
            if (!dim.equals(o.dim)) return Double.MAX_VALUE;
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return dx * dx + dy * dy + dz * dz;
        }
        public String coords() { return x + ", " + y + ", " + z; }
    }

    public record Cell(String dim, int cx, int cz) {
        public static Cell of(Pos p) {
            return new Cell(p.dim, Math.floorDiv(p.x, CELL_SIZE), Math.floorDiv(p.z, CELL_SIZE));
        }
    }

    public static final class CellStat {
        public long ticks, indoorTicks, lastSeen;
        public int visits, y;
        public final Map<Cell, Integer> next = new LinkedHashMap<>();
    }

    public record Event(int day, String kind, String detail, Pos pos) {}

    public enum Activity { WALK, SPRINT, SNEAK, SWIM, RIDE, GLIDE, IDLE }

    public enum Reaction { FLED, APPROACHED, ATTACKED, FROZE }

    public String name = "you";
    public long observedTicks;
    public long undergroundTicks, nightTicks, indoorTicks, aloneTicks, companyTicks;
    public final long[] activity = new long[Activity.values().length];
    public final int[] reactions = new int[Reaction.values().length];
    public int timesSeen, lookBacks, chatMessages, doorsUsed, doorsLeftOpen, sleeps, attacksOnIt;
    public long voiceTicks, voiceUndergroundTicks;
    public double distance;
    public final Map<String, Integer> mined = new LinkedHashMap<>();
    public final Map<String, Integer> killed = new LinkedHashMap<>();
    public final Map<String, Integer> opened = new LinkedHashMap<>();
    public final Map<String, Integer> eaten = new LinkedHashMap<>();
    public final Map<String, Integer> held = new LinkedHashMap<>();
    public final Map<String, Pos> firsts = new LinkedHashMap<>();
    public final Map<Cell, CellStat> cells = new LinkedHashMap<>();
    public final List<Event> events = new ArrayList<>();
    public Pos bed, lastPos;
    private Cell lastCell;

    public int day() { return (int) (observedTicks / TICKS_PER_DAY) + 1; }

    public static void count(Map<String, Integer> map, String key, int n) {
        map.merge(key, n, Integer::sum);
        if (map.size() > MAX_TALLY_KEYS) {
            map.entrySet().stream().min(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey).ifPresent(map::remove);
        }
    }

    /** One movement sample covering {@code ticks} game ticks. */
    public void sample(Pos p, int ticks, Activity act, boolean underground, boolean night,
                       boolean indoors, boolean alone) {
        observedTicks += ticks;
        activity[act.ordinal()] += ticks;
        if (underground) undergroundTicks += ticks;
        if (night) nightTicks += ticks;
        if (indoors) indoorTicks += ticks;
        if (alone) aloneTicks += ticks; else companyTicks += ticks;
        if (lastPos != null && lastPos.dim.equals(p.dim)) {
            double d = Math.sqrt(lastPos.distSq(p));
            if (d < 64) distance += d; // larger jumps are teleports, not travel
        }
        lastPos = p;

        Cell c = Cell.of(p);
        CellStat s = cells.get(c);
        if (s == null) {
            if (cells.size() >= MAX_CELLS) evictCell();
            s = new CellStat();
            cells.put(c, s);
        }
        s.ticks += ticks;
        if (indoors) s.indoorTicks += ticks;
        s.lastSeen = observedTicks;
        s.y = p.y;
        if (!c.equals(lastCell)) {
            s.visits++;
            CellStat prev = lastCell == null ? null : cells.get(lastCell);
            if (prev != null && lastCell.dim.equals(c.dim)) {
                prev.next.merge(c, 1, Integer::sum);
                if (prev.next.size() > 8) {
                    prev.next.entrySet().stream().min(Map.Entry.comparingByValue())
                            .map(Map.Entry::getKey).ifPresent(prev.next::remove);
                }
            }
            lastCell = c;
        }
    }

    private void evictCell() {
        cells.entrySet().stream()
                .min(Comparator.comparingLong(e -> e.getValue().ticks))
                .map(Map.Entry::getKey).ifPresent(cells::remove);
    }

    /** Records the first time something happens. Returns true if it was new. */
    public boolean first(String key, Pos p) {
        if (firsts.containsKey(key) || firsts.size() >= MAX_TALLY_KEYS) return false;
        firsts.put(key, p);
        event("first", key, p);
        return true;
    }

    public void event(String kind, String detail, Pos p) {
        events.add(new Event(day(), kind, detail, p));
        // drop the oldest "first" events last; they make the best book material
        while (events.size() > MAX_EVENTS) {
            int drop = 0;
            for (int i = 0; i < events.size(); i++) {
                if (!events.get(i).kind.equals("first")) { drop = i; break; }
            }
            events.remove(drop);
        }
    }

    public void slept(Pos p) {
        sleeps++;
        bed = p;
        first("bed", p);
    }

    public void reacted(Reaction r, Pos p) {
        reactions[r.ordinal()]++;
        event("reaction", r.name(), p);
    }

    /** Where they spend their life: the bed if known, else the most lived-in indoor cell. */
    public Pos home() {
        if (bed != null) return bed;
        Map.Entry<Cell, CellStat> best = null;
        for (var e : cells.entrySet()) {
            if (best == null || e.getValue().indoorTicks > best.getValue().indoorTicks) best = e;
        }
        if (best == null || best.getValue().indoorTicks < 1200) return null;
        Cell c = best.getKey();
        return new Pos(c.dim, c.cx * CELL_SIZE + 8, best.getValue().y, c.cz * CELL_SIZE + 8);
    }

    /** Markov guess of where they go next from the cell they are in. Null if unsure. */
    public Pos predictNext(Pos from) {
        CellStat s = cells.get(Cell.of(from));
        if (s == null || s.next.isEmpty()) return null;
        int total = 0;
        Map.Entry<Cell, Integer> best = null;
        for (var e : s.next.entrySet()) {
            total += e.getValue();
            if (best == null || e.getValue() > best.getValue()) best = e;
        }
        if (total < 3 || best.getValue() * 2 < total) return null;
        Cell c = best.getKey();
        CellStat t = cells.get(c);
        return new Pos(c.dim, c.cx * CELL_SIZE + 8, t == null ? from.y : t.y, c.cz * CELL_SIZE + 8);
    }

    public static Map.Entry<String, Integer> top(Map<String, Integer> map) {
        return map.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
    }

    public double share(long ticks) { return observedTicks == 0 ? 0 : (double) ticks / observedTicks; }

    /** 0..100. Breadth matters more than raw time, so idling AFK teaches it little. */
    public int knowledge() {
        double k = 0;
        k += Math.min(observedTicks / (double) TICKS_PER_DAY * 5, 20);
        k += Math.min(cells.size() / 3.0, 22);
        k += home() != null ? 10 : 0;
        k += Math.min(sleeps * 2, 8);
        k += Math.min(mined.size(), 8) + Math.min(killed.size(), 6) + Math.min(opened.size() * 2, 6)
                + Math.min(eaten.size() * 2, 4);
        k += Math.min(timesSeen * 2 + lookBacks / 4.0 + attacksOnIt * 3, 12);
        k += Math.min(firsts.size() / 2.0, 6);
        return (int) Math.min(100, k);
    }

    // ---- persistence ----

    static void writePos(DataOutput o, Pos p) throws IOException {
        o.writeBoolean(p != null);
        if (p == null) return;
        o.writeUTF(p.dim);
        o.writeInt(p.x);
        o.writeInt(p.y);
        o.writeInt(p.z);
    }

    static Pos readPos(DataInput i) throws IOException {
        return i.readBoolean() ? new Pos(i.readUTF(), i.readInt(), i.readInt(), i.readInt()) : null;
    }

    private static void writeMap(DataOutput o, Map<String, Integer> m) throws IOException {
        o.writeInt(m.size());
        for (var e : m.entrySet()) {
            o.writeUTF(e.getKey());
            o.writeInt(e.getValue());
        }
    }

    private static void readMap(DataInput i, Map<String, Integer> m) throws IOException {
        for (int n = i.readInt(); n > 0; n--) m.put(i.readUTF(), i.readInt());
    }

    private static void writeCell(DataOutput o, Cell c) throws IOException {
        o.writeUTF(c.dim);
        o.writeInt(c.cx);
        o.writeInt(c.cz);
    }

    private static Cell readCell(DataInput i) throws IOException {
        return new Cell(i.readUTF(), i.readInt(), i.readInt());
    }

    public void write(DataOutput o) throws IOException {
        o.writeInt(FORMAT);
        o.writeUTF(name);
        for (long v : new long[]{observedTicks, undergroundTicks, nightTicks, indoorTicks, aloneTicks,
                companyTicks, voiceTicks, voiceUndergroundTicks}) o.writeLong(v);
        for (long v : activity) o.writeLong(v);
        for (int v : reactions) o.writeInt(v);
        for (int v : new int[]{timesSeen, lookBacks, chatMessages, doorsUsed, doorsLeftOpen, sleeps, attacksOnIt})
            o.writeInt(v);
        o.writeDouble(distance);
        writeMap(o, mined);
        writeMap(o, killed);
        writeMap(o, opened);
        writeMap(o, eaten);
        writeMap(o, held);
        o.writeInt(firsts.size());
        for (var e : firsts.entrySet()) {
            o.writeUTF(e.getKey());
            writePos(o, e.getValue());
        }
        o.writeInt(cells.size());
        for (var e : cells.entrySet()) {
            writeCell(o, e.getKey());
            CellStat s = e.getValue();
            o.writeLong(s.ticks);
            o.writeLong(s.indoorTicks);
            o.writeLong(s.lastSeen);
            o.writeInt(s.visits);
            o.writeInt(s.y);
            o.writeInt(s.next.size());
            for (var n : s.next.entrySet()) {
                writeCell(o, n.getKey());
                o.writeInt(n.getValue());
            }
        }
        o.writeInt(events.size());
        for (Event e : events) {
            o.writeInt(e.day);
            o.writeUTF(e.kind);
            o.writeUTF(e.detail);
            writePos(o, e.pos);
        }
        writePos(o, bed);
    }

    public static Profile read(DataInput i) throws IOException {
        if (i.readInt() != FORMAT) throw new IOException("unknown profile format");
        Profile p = new Profile();
        p.name = i.readUTF();
        p.observedTicks = i.readLong();
        p.undergroundTicks = i.readLong();
        p.nightTicks = i.readLong();
        p.indoorTicks = i.readLong();
        p.aloneTicks = i.readLong();
        p.companyTicks = i.readLong();
        p.voiceTicks = i.readLong();
        p.voiceUndergroundTicks = i.readLong();
        for (int k = 0; k < p.activity.length; k++) p.activity[k] = i.readLong();
        for (int k = 0; k < p.reactions.length; k++) p.reactions[k] = i.readInt();
        p.timesSeen = i.readInt();
        p.lookBacks = i.readInt();
        p.chatMessages = i.readInt();
        p.doorsUsed = i.readInt();
        p.doorsLeftOpen = i.readInt();
        p.sleeps = i.readInt();
        p.attacksOnIt = i.readInt();
        p.distance = i.readDouble();
        readMap(i, p.mined);
        readMap(i, p.killed);
        readMap(i, p.opened);
        readMap(i, p.eaten);
        readMap(i, p.held);
        for (int n = i.readInt(); n > 0; n--) p.firsts.put(i.readUTF(), readPos(i));
        for (int n = i.readInt(); n > 0; n--) {
            Cell c = readCell(i);
            CellStat s = new CellStat();
            s.ticks = i.readLong();
            s.indoorTicks = i.readLong();
            s.lastSeen = i.readLong();
            s.visits = i.readInt();
            s.y = i.readInt();
            for (int m = i.readInt(); m > 0; m--) s.next.put(readCell(i), i.readInt());
            p.cells.put(c, s);
        }
        for (int n = i.readInt(); n > 0; n--)
            p.events.add(new Event(i.readInt(), i.readUTF(), i.readUTF(), readPos(i)));
        p.bed = readPos(i);
        return p;
    }
}
