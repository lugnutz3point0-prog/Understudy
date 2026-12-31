import dev.understudy.core.Animator;
import dev.understudy.core.BookWriter;
import dev.understudy.core.Memory;
import dev.understudy.core.Mind;
import dev.understudy.core.Profile;
import dev.understudy.core.Rig;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Tests for everything that does not need the game running. Run: ./gradlew coreTest */
public final class CoreTests {
    private static int checks, failures;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    private static Profile.Pos at(int x, int z) {
        return new Profile.Pos("minecraft:overworld", x, 64, z);
    }

    /** A player who lives at 0,0 and walks a regular route east and back. */
    private static Profile veteran(int days) {
        Profile p = new Profile();
        p.name = "Alex";
        for (int sec = 0; sec < days * 1200; sec++) {
            int step = sec % 120;
            int x = step < 60 ? step * 3 : (120 - step) * 3;
            boolean indoors = step < 5 || step > 115;
            p.sample(at(x, (sec / 1200) * 20), 20, Profile.Activity.WALK, false, sec % 1200 > 600, indoors, true);
        }
        p.slept(at(2, 0));
        p.slept(at(2, 0));
        for (String b : new String[]{"stone", "dirt", "oak_log", "coal_ore", "iron_ore", "sand", "gravel", "clay"})
            Profile.count(p.mined, "minecraft:" + b, b.equals("oak_log") ? 80 : 9);
        for (String e : new String[]{"zombie", "cow", "spider"}) Profile.count(p.killed, "minecraft:" + e, 4);
        Profile.count(p.opened, "minecraft:chest", 30);
        Profile.count(p.eaten, "minecraft:bread", 12);
        p.first("ore:minecraft:diamond_ore", at(40, -12));
        p.timesSeen = 4;
        p.lookBacks = 9;
        return p;
    }

    public static void main(String[] args) throws Exception {
        profile();
        stages();
        mind();
        books();
        persistence();
        animation();
        System.out.println((checks - failures) + "/" + checks + " checks passed");
        if (failures > 0) System.exit(1);
    }

    private static void profile() {
        Profile p = veteran(3);
        check(p.day() == 4, "day counter, got " + p.day());
        check(p.home() != null && p.home().x() == 2, "bed is home");
        check(p.predictNext(at(40, 0)) != null, "a repeated route is predictable");
        check(p.predictNext(at(9000, 9000)) == null, "no prediction for unknown places");
        check(p.distance > 1000, "distance accumulates");
        double before = p.distance;
        p.sample(at(100000, 0), 20, Profile.Activity.WALK, false, false, false, true);
        check(p.distance == before, "teleports are not counted as travel");

        Profile idle = new Profile();
        for (int i = 0; i < 20000; i++) idle.sample(at(0, 0), 20, Profile.Activity.IDLE, false, false, false, true);
        check(idle.knowledge() < Mind.Stage.SHADOW.knowledge, "standing still teaches little: " + idle.knowledge());

        Profile roam = new Profile();
        for (int i = 0; i < 5000; i++) roam.sample(at(i * 16, 0), 20, Profile.Activity.WALK, false, false, false, true);
        for (int i = 0; i < 1000; i++) Profile.count(roam.mined, "mod:block_" + i, 1);
        check(roam.cells.size() <= 400 && roam.mined.size() <= 120, "memory is bounded");
    }

    private static void stages() {
        check(Mind.progress(Mind.Stage.UNSEEN, new Profile(), 1) == Mind.Stage.UNSEEN, "no progress without data");
        Profile p = veteran(10);
        Mind.Stage s = Mind.Stage.UNSEEN;
        for (int i = 1; i <= 4; i++) {
            Mind.Stage next = Mind.progress(s, p, 1);
            check(next.ordinal() == i, "one stage at a time, reached " + next + " knowledge " + p.knowledge());
            s = next;
        }
        check(Mind.progress(s, new Profile(), 1) == Mind.Stage.HUNT, "never regresses");
        check(Mind.progress(Mind.Stage.SHADOW, veteran(3), 1) == Mind.Stage.SHADOW, "time gate holds");
    }

    private static Mind.Situation situation(double distance, boolean seen) {
        Mind.Situation s = new Mind.Situation();
        s.distance = distance;
        s.seen = s.subjectSees = seen;
        s.alone = true;
        return s;
    }

    private static void mind() {
        Profile p = new Profile();
        Mind m = new Mind(new Random(1));
        check(m.decide(situation(100, false), Mind.Stage.UNSEEN, p, 3) == Mind.Intent.CREEP, "closes in from far");
        check(m.decide(situation(50, true), Mind.Stage.UNSEEN, p, 3) == Mind.Intent.STARE, "freezes when seen");
        Mind.Intent i = Mind.Intent.STARE;
        for (int t = 0; t < 100 && i == Mind.Intent.STARE; t++)
            i = m.decide(situation(50, true), Mind.Stage.UNSEEN, p, 3);
        check(i == Mind.Intent.WITHDRAW, "withdraws after being stared at");

        // never attacks before the hunt unless hurt
        Mind early = new Mind(new Random(2));
        boolean attacked = false;
        for (int t = 0; t < 20000; t++)
            attacked |= early.decide(situation(5, false), Mind.Stage.INTIMATE, p, 3) == Mind.Intent.ATTACK;
        check(!attacked, "no unprovoked attack before the final stage");

        Mind hunter = new Mind(new Random(3));
        int firstAttack = -1;
        for (int t = 0; t < 20000 && firstAttack < 0; t++)
            if (hunter.decide(situation(10, false), Mind.Stage.HUNT, p, 3) == Mind.Intent.ATTACK) firstAttack = t;
        check(firstAttack > 20, "hunts, but builds up to it: " + firstAttack);

        Mind company = new Mind(new Random(4));
        Mind.Situation together = situation(10, false);
        together.alone = false;
        boolean attackedGroup = false;
        for (int t = 0; t < 5000; t++)
            attackedGroup |= company.decide(together, Mind.Stage.HUNT, p, 3) == Mind.Intent.ATTACK;
        check(!attackedGroup, "waits until its subject is alone");

        Mind.Situation hurt = situation(5, true);
        hurt.provoked = true;
        check(new Mind(new Random(5)).decide(hurt, Mind.Stage.TRACES, p, 3) == Mind.Intent.ATTACK, "defends itself");
    }

    private static String text(BookWriter.Book b) {
        return String.join(" ", b.pages()).replace('\n', ' ');
    }

    private static void books() {
        String empty = text(BookWriter.write(new Profile(), Mind.Stage.SHADOW, 1));
        for (String claim : new String[]{"They break", "They eat", "What they kill", "Where they sleep", "They talk",
                "They died", "turned round", "doors"})
            check(!empty.contains(claim), "an empty profile must not claim: " + claim);

        Profile p = veteran(6);
        p.event("death", "fall", at(7, 7));
        BookWriter.Book early = BookWriter.write(p, Mind.Stage.TRACES, 1);
        BookWriter.Book late = BookWriter.write(p, Mind.Stage.INTIMATE, 2);
        String t = text(late);
        check(t.contains("oak log") && t.contains("bread") && t.contains("2, 64, 0"), "facts appear: " + t);
        check(t.contains("40, 64, -12"), "the diamond find is recorded");
        check(t.length() > text(early).length(), "later books are more detailed");
        check(late.title().length() <= 32, "title fits");
        for (Mind.Stage s : Mind.Stage.values()) {
            BookWriter.Book b = BookWriter.write(p, s, 1);
            check(!b.pages().isEmpty() && b.pages().size() <= 60, "page count");
            for (String page : b.pages()) {
                String[] lines = page.split("\n");
                check(lines.length <= 13, "lines per page: " + lines.length);
                for (String line : lines) check(line.length() <= 19, "line width: " + line);
            }
        }
    }

    private static void persistence() throws Exception {
        Memory m = new Memory();
        UUID id = UUID.randomUUID();
        m.subject = id;
        m.stage = Mind.Stage.INTIMATE;
        m.health = 612.5f;
        m.tallies = 3;
        m.woundsByType.put("minecraft:netherite_sword", 12);
        m.profiles.put(id, veteran(5));
        Random r = new Random(9);
        for (int i = 0; i < 40; i++) m.profiles.put(new UUID(r.nextLong(), r.nextLong()), veteran(1));

        List<String> saved = m.save();
        for (String part : saved) check(part.length() <= 30000, "each piece fits in an NBT string");
        Memory back = Memory.load(saved);
        check(back.subject.equals(id) && back.body == null && back.stage == m.stage, "header survives");
        check(back.health == 612.5f && back.woundsByType.get("minecraft:netherite_sword") == 12, "wounds survive");
        Profile a = m.profiles.get(id), b = back.profiles.get(id);
        check(a.knowledge() == b.knowledge() && a.home().equals(b.home()) && a.events.equals(b.events)
                && a.mined.equals(b.mined) && a.cells.keySet().equals(b.cells.keySet()), "profile survives");
        check(back.profiles.size() == 41, "all players survive");
        check(Memory.load(List.of()).stage == Mind.Stage.UNSEEN, "new world");
        try {
            Memory.load(List.of("not a save"));
            check(false, "corrupt data is rejected");
        } catch (IllegalStateException expected) {
            check(true, "");
        }
    }

    private static boolean finite(Animator.Pose pose, Rig rig) {
        for (var e : pose.all().entrySet()) {
            if (!rig.bones.containsKey(e.getKey())) return false; // a typo would silently animate nothing
            for (float v : e.getValue()) if (!Float.isFinite(v)) return false;
        }
        return true;
    }

    /** Largest change in any rotation between two frames. */
    private static float jump(Animator.Pose a, Animator.Pose b, Rig rig) {
        float worst = 0;
        for (String bone : rig.bones.keySet()) {
            for (int i = 0; i < 3; i++) worst = Math.max(worst, Math.abs(a.get(bone)[i] - b.get(bone)[i]));
        }
        return worst;
    }

    private static void animation() {
        Rig body = Rig.understudy(), mite = Rig.mite();
        Random r = new Random(11);
        for (int i = 0; i < 2000; i++) {
            Animator.Input in = new Animator.Input();
            in.age = r.nextFloat() * 100000;
            in.limbPhase = r.nextFloat() * 1000;
            in.limbSpeed = r.nextFloat();
            in.headYaw = r.nextFloat() * 4 - 2;
            in.stalk = r.nextFloat();
            in.stare = r.nextFloat();
            in.crouch = r.nextFloat();
            in.awareness = r.nextFloat();
            in.attack = r.nextBoolean() ? r.nextFloat() : -1;
            Animator.Pose pose = Animator.understudy(in);
            check(finite(pose, body), "pose is valid");
            check(Math.abs(body.lowest(pose, true) - 24) < 0.01f, "feet on the floor");
            check(finite(Animator.mite(in.age, in.limbPhase, in.limbSpeed, r.nextFloat()), mite), "mite pose");
        }
        Animator.Pose previous = null;
        Animator.Input in = new Animator.Input();
        float worstDeath = 0, worstSwing = 0;
        for (float t = 0; t < 360; t += 0.25f) {
            in.age = t;
            in.dying = t;
            Animator.Pose pose = Animator.understudy(in);
            if (previous != null) worstDeath = Math.max(worstDeath, jump(previous, pose, body));
            previous = pose;
        }
        check(worstDeath < 0.2f, "death has no pops: " + worstDeath);
        check(body.lowest(previous, false) - 24 < 0.01f, "corpse rests on the floor");
        previous = null;
        in = new Animator.Input();
        for (int k = 0; k <= 88; k++) {
            in.attack = k / 88f;
            Animator.Pose pose = Animator.understudy(in);
            if (previous != null) worstSwing = Math.max(worstSwing, jump(previous, pose, body));
            previous = pose;
        }
        check(worstSwing < 0.6f, "attack is continuous: " + worstSwing);
    }
}
