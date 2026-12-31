package dev.understudy.core;

import java.util.HashMap;
import java.util.Map;

/**
 * Procedural animation. Pure functions from a few blend values to per-bone offsets, so the motion is
 * continuous (no keyframe pops) and every state can cross-fade into every other.
 */
public final class Animator {
    public static final class Pose {
        private final Map<String, float[]> offsets = new HashMap<>();

        /** rx, ry, rz, tx, ty, tz relative to the rest pose. */
        public float[] get(String bone) {
            return offsets.computeIfAbsent(bone, k -> new float[6]);
        }

        public Map<String, float[]> all() { return offsets; }

        private void rot(String bone, float x, float y, float z) {
            float[] o = get(bone);
            o[0] += x;
            o[1] += y;
            o[2] += z;
        }

        private void move(String bone, float x, float y, float z) {
            float[] o = get(bone);
            o[3] += x;
            o[4] += y;
            o[5] += z;
        }
    }

    public static final class Input {
        public float age;                  // ticks, with partial
        public float limbPhase, limbSpeed; // vanilla limb swing
        public float headYaw, headPitch;   // radians, relative to body
        public float stalk, stare, crouch, climb; // blend weights 0..1
        public float awareness;            // 0..1, how much it has learned
        public float attack = -1;          // 0..1 through a swing, -1 if not attacking
        public float dying = -1;           // ticks since death began, -1 if alive
    }

    public static final int COLLAPSE_TICKS = 50;
    public static final int SWARM_START = 90;
    public static final int SWARM_END = 260;

    static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

    static float smooth(float v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    static float ramp(float t, float from, float to) { return smooth((t - from) / (to - from)); }

    private static int side(String s) { return s.equals("L") ? 1 : -1; }

    private static float sin(float v) { return (float) Math.sin(v); }

    private static float cos(float v) { return (float) Math.cos(v); }

    private static final Rig BODY = Rig.understudy();
    public static final float FLOOR = 24;

    /** The pose for this frame, with the lowest part of the body resting exactly on the floor. */
    public static Pose understudy(Input in) {
        Pose p = new Pose();
        if (in.dying >= 0) {
            death(p, in);
            float all = ramp(in.dying, 14, 30); // knees and hands take over from the feet
            float low = BODY.lowest(p, true) * (1 - all) + BODY.lowest(p, false) * all;
            p.move("hips", 0, FLOOR - low, 0);
            return p;
        }
        living(p, in);
        if (in.climb < 1) p.move("hips", 0, (FLOOR - BODY.lowest(p, true)) * (1 - smooth(in.climb)), 0);
        return p;
    }

    private static void living(Pose p, Input in) {
        float t = in.age;
        float walk = clamp(in.limbSpeed * 1.6f);
        float still = 1 - walk;
        float stare = smooth(in.stare);
        float stalk = smooth(in.stalk);
        float crouch = smooth(in.crouch);

        // Breathing that almost stops when it is being looked at.
        float breath = sin(t * 0.065f) * (1 - 0.85f * stare);
        p.rot("ribs", breath * 0.025f * still, 0, 0);
        p.rot("chest", breath * 0.018f * still, 0, 0);
        p.move("chest", 0, -0.25f * breath * still, 0);
        p.rot("armL", 0, 0, -breath * 0.02f);
        p.rot("armR", 0, 0, breath * 0.02f);

        // Slow weight shift, as if it has been standing there for hours.
        float sway = sin(t * 0.017f) * still * (1 - stare);
        p.rot("hips", 0, 0, sway * 0.025f);
        p.rot("spine", 0, 0, -sway * 0.035f);

        // Head: follows its subject further than a neck should, and tilts as it thinks.
        float tilt = (sin(t * 0.011f) + sin(t * 0.0047f)) * 0.5f;
        float cock = smooth((tilt - 0.2f) * 2.5f) - smooth((-tilt - 0.2f) * 2.5f);
        float interest = Math.max(stare, in.awareness * 0.6f);
        p.rot("neck", in.headPitch * 0.3f, in.headYaw * 0.35f, cock * 0.18f * interest);
        p.rot("head", in.headPitch * 0.7f, in.headYaw * 0.65f, cock * 0.42f * interest + stare * 0.10f);

        // Fingers move on their own, one after another.
        for (int f = 0; f < 3; f++) {
            float ripple = sin(t * 0.09f - f * 1.3f) * (0.10f + 0.18f * stalk) * (1 - stare);
            p.rot("fingerAL" + f, ripple, 0, 0);
            p.rot("fingerBL" + f, ripple * 1.4f, 0, 0);
            float other = sin(t * 0.077f - f * 1.1f + 2) * (0.10f + 0.18f * stalk) * (1 - stare);
            p.rot("fingerAR" + f, other, 0, 0);
            p.rot("fingerBR" + f, other * 1.4f, 0, 0);
        }
        // Rare twitch.
        float twitchClock = (t % 173) / 173f;
        if (twitchClock < 0.03f && stare < 0.5f) {
            float k = sin(twitchClock / 0.03f * (float) Math.PI);
            p.rot("head", 0, 0, 0.3f * k);
            p.rot("armR", -0.12f * k, 0, 0.08f * k);
        }

        // Gait: long, rolling strides. Stalking lifts the feet high and places them slowly.
        float phase = in.limbPhase * (0.55f - 0.15f * stalk);
        for (int side : new int[]{1, -1}) {
            String s = side > 0 ? "L" : "R";
            float ph = phase + (side > 0 ? 0 : (float) Math.PI);
            float swing = sin(ph);
            float lift = Math.max(0, cos(ph));
            p.rot("leg" + s, swing * (0.55f + 0.1f * stalk) * walk - lift * 0.35f * stalk * walk, 0, 0);
            p.rot("shin" + s, lift * (0.75f + 0.5f * stalk) * walk, 0, 0);
            p.rot("foot" + s, -swing * 0.2f * walk - lift * 0.25f * walk, 0, 0);
            p.rot("arm" + s, -swing * 0.30f * walk * (1 - stalk * 0.7f), 0, 0);
            p.rot("fore" + s, -lift * 0.18f * walk, 0, 0);
        }
        p.rot("spine", 0, sin(phase) * 0.09f * walk, 0);
        p.rot("chest", 0, -sin(phase) * 0.12f * walk, 0);

        // Stalking posture: low, forward, hands held out ready.
        if (stalk > 0) {
            p.rot("spine", 0.30f * stalk, 0, 0);
            p.rot("ribs", 0.20f * stalk, 0, 0);
            p.rot("neck", -0.15f * stalk, 0, 0);
            p.rot("head", -0.35f * stalk, 0, 0);
            for (String s : new String[]{"L", "R"}) {
                p.rot("leg" + s, -0.30f * stalk, 0, 0);
                p.rot("shin" + s, 0.55f * stalk, 0, 0);
                p.rot("foot" + s, -0.25f * stalk, 0, 0);
                p.rot("arm" + s, -0.65f * stalk, 0, 0);
                p.rot("fore" + s, -0.55f * stalk, 0, 0);
            }
        }

        // Caught: it straightens to full height and hangs completely still.
        if (stare > 0) {
            p.rot("spine", -0.12f * stare, 0, 0);
            p.rot("ribs", -0.12f * stare, 0, 0);
            p.rot("armL", 0.22f * stare, 0, 0.05f * stare);
            p.rot("armR", 0.22f * stare, 0, -0.05f * stare);
            p.rot("jaw", 0.20f * stare * in.awareness, 0, 0);
        }

        // Folding itself to fit under low ceilings.
        if (crouch > 0) {
            p.rot("spine", 0.65f * crouch, 0, 0);
            p.rot("ribs", 0.45f * crouch, 0, 0);
            p.rot("neck", -0.3f * crouch, 0, 0);
            p.rot("head", -0.75f * crouch, 0, 0);
            for (String s : new String[]{"L", "R"}) {
                p.rot("leg" + s, -0.9f * crouch, 0, 0);
                p.rot("shin" + s, 1.55f * crouch, 0, 0);
                p.rot("foot" + s, -0.65f * crouch, 0, 0);
                p.rot("arm" + s, -2.15f * crouch, 0, -side(s) * 0.22f * crouch);
                p.rot("fore" + s, -0.15f * crouch, 0, 0);
                p.rot("hand" + s, 0.9f * crouch, 0, 0);
            }
        }

        if (in.climb > 0) {
            float c = smooth(in.climb);
            float reach = sin(t * 0.55f);
            p.rot("spine", 0.2f * c, 0, 0);
            p.rot("head", -0.3f * c, 0, 0);
            p.rot("armL", (-2.3f + reach * 0.6f) * c, 0, 0);
            p.rot("armR", (-2.3f - reach * 0.6f) * c, 0, 0);
            p.rot("legL", (-0.4f - reach * 0.5f) * c, 0, 0);
            p.rot("legR", (-0.4f + reach * 0.5f) * c, 0, 0);
        }

        if (in.attack >= 0) attack(p, clamp(in.attack));
    }

    /** Wind up (readable, so it can be dodged), snap forward, recover. */
    private static void attack(Pose p, float a) {
        float wind = ramp(a, 0, 0.42f) * (1 - ramp(a, 0.42f, 0.56f));
        float hit = ramp(a, 0.42f, 0.56f) * (1 - ramp(a, 0.66f, 1f));
        for (int side : new int[]{1, -1}) {
            String s = side > 0 ? "L" : "R";
            p.rot("arm" + s, 0.7f * wind - 2.0f * hit, 0, -side * (0.75f * wind - 0.1f * hit));
            p.rot("fore" + s, -1.1f * wind + 0.15f * hit, 0, 0);
            p.rot("hand" + s, -0.5f * hit, 0, 0);
            for (int f = 0; f < 3; f++) {
                p.rot("fingerA" + s + f, -0.3f * wind, 0, (1 - f) * 0.3f * wind);
                p.rot("fingerB" + s + f, -0.7f * hit, 0, 0);
            }
        }
        p.rot("spine", -0.3f * wind + 0.55f * hit, 0, 0);
        p.rot("ribs", -0.15f * wind + 0.25f * hit, 0, 0);
        p.rot("head", 0.2f * wind - 0.55f * hit, 0, 0);
        p.rot("jaw", 0.25f * wind + 0.9f * hit, 0, 0);
        p.move("hips", 0, 0, 1.5f * wind - 4 * hit);
        for (String s : new String[]{"L", "R"}) {
            p.rot("leg" + s, -0.2f * wind - 0.35f * hit, 0, 0);
            p.rot("shin" + s, 0.4f * wind + 0.5f * hit, 0, 0);
            p.rot("foot" + s, -0.2f * wind - 0.15f * hit, 0, 0);
        }
    }

    /** Stagger, knees give way, torso folds, then it lies there while something moves inside it. */
    private static void death(Pose p, Input in) {
        float t = in.dying;
        float stagger = ramp(t, 0, 10) * (1 - ramp(t, 14, 26));
        float kneel = ramp(t, 10, 30);
        float fall = ramp(t, 28, COLLAPSE_TICKS);
        p.rot("spine", -0.35f * stagger, 0, 0.2f * stagger);
        p.rot("head", -0.7f * stagger, 0.3f * stagger, 0);
        p.rot("armL", -0.8f * stagger, 0, -0.5f * stagger);
        p.rot("armR", 0.4f * stagger, 0, 0.3f * stagger);

        // Knees, then face down. The hips drop from standing height to just above the floor.
        p.move("hips", 0, 0, 5 * fall);
        float prone = 1.40f * fall;
        p.rot("hips", prone, 0, 0.06f * fall);
        p.rot("spine", -0.16f * fall + 0.1f * kneel * (1 - fall), 0, 0.05f * fall);
        p.rot("ribs", -0.14f * fall, 0, 0);
        p.rot("chest", -0.08f * fall, 0, 0);
        p.rot("neck", -0.12f * fall, 0, 0);
        p.rot("head", 0.3f * kneel * (1 - fall) + 0.25f * fall, 0.9f * fall, 0.3f * fall);
        for (int side : new int[]{1, -1}) {
            String s = side > 0 ? "L" : "R";
            // legs end up trailing flat behind; counter-rotate the prone hips
            p.rot("leg" + s, -0.35f * kneel * (1 - fall) + (0.40f - prone + 1.57f) * fall, 0, -side * 0.22f * fall);
            p.rot("shin" + s, 1.25f * kneel * (1 - fall) - 0.75f * fall, 0, 0);
            p.rot("foot" + s, 0.35f * fall + 0.9f * fall, 0, 0);
            // one arm thrown out ahead of the head, the other trapped back along its side
            p.rot("arm" + s, (side > 0 ? -2.75f : 0.42f) * fall, 0, -side * (side > 0 ? 0.35f : 0.28f) * fall);
            p.rot("fore" + s, (side > 0 ? 0.20f : 0.24f) * fall, 0, 0);
        }

        // The body keeps moving after it should have stopped.
        float crawl = ramp(t, COLLAPSE_TICKS + 10, SWARM_START) * (1 - ramp(t, SWARM_END - 30, SWARM_END + 40));
        if (crawl > 0) {
            float a = sin(t * 0.9f), b = sin(t * 1.37f + 1), c = sin(t * 0.43f + 2);
            p.rot("ribs", a * 0.07f * crawl, 0, b * 0.05f * crawl);
            p.move("chest", b * 0.35f * crawl, -Math.abs(c) * 1.2f * crawl, 0);
            p.rot("chest", 0, c * 0.08f * crawl, 0);
            p.rot("jaw", (1.0f + a * 0.12f) * crawl, 0, 0);
            p.rot("fingerAR0", b * 0.4f * crawl, 0, 0);
            p.rot("fingerAL2", a * 0.4f * crawl, 0, 0);
        }
        p.rot("jaw", 0.45f * ramp(t, SWARM_END, SWARM_END + 40), 0, 0);
    }

    /** Alternating tripod gait, so three feet are always down. */
    public static Pose mite(float age, float limbPhase, float limbSpeed, float emerge) {
        Pose p = new Pose();
        float walk = clamp(limbSpeed * 2.5f);
        float phase = limbPhase * 2.4f;
        for (int side : new int[]{1, -1}) {
            String s = side > 0 ? "L" : "R";
            for (int i = 0; i < 3; i++) {
                boolean a = (i % 2 == 0) == (side > 0);
                float ph = phase + (a ? 0 : (float) Math.PI);
                float idle = sin(age * 0.6f + i * 2.1f + side) * 0.05f;
                p.rot("legA" + s + i, 0, side * cos(ph) * 0.45f * walk,
                        -side * (Math.max(0, sin(ph)) * 0.4f * walk + idle));
                p.rot("legB" + s + i, 0, 0, side * Math.max(0, sin(ph)) * 0.25f * walk);
            }
            p.rot("mandible" + s, 0, side * Math.abs(sin(age * 0.8f)) * 0.3f, 0);
            p.rot("feeler" + s, sin(age * 0.37f + side) * 0.3f, sin(age * 0.23f + side * 2) * 0.3f, 0);
        }
        p.move("thorax", 0, -Math.abs(sin(phase)) * 0.25f * walk, 0);
        p.rot("thorax", 0, sin(phase) * 0.08f * walk, 0);
        p.rot("abdomen", sin(age * 0.2f) * 0.06f, -sin(phase) * 0.14f * walk, 0);
        if (emerge < 1) {
            // squirming out: nose up, legs scrabbling
            float e = 1 - clamp(emerge);
            p.rot("thorax", -0.9f * e, sin(age * 1.7f) * 0.5f * e, sin(age * 2.3f) * 0.4f * e);
            p.move("thorax", 0, 2.5f * e, 0);
            for (int i = 0; i < 3; i++) {
                p.rot("legAL" + i, 0, sin(age * 2.1f + i) * 0.7f * e, 0);
                p.rot("legAR" + i, 0, sin(age * 2.4f + i + 1) * 0.7f * e, 0);
            }
        }
        return p;
    }
}
