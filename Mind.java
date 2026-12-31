package dev.understudy.core;

import java.util.Random;

/** The decision layer: what stage the hunt is in and what the creature wants right now. */
public final class Mind {
    public enum Stage {
        UNSEEN(0, 0, 44, 64), TRACES(12, 1.0, 30, 48), SHADOW(30, 2.5, 18, 32),
        INTIMATE(50, 5.0, 10, 20), HUNT(70, 8.0, 5, 12);

        public final int knowledge;
        public final double days;
        public final int minDist, maxDist;

        Stage(int knowledge, double days, int minDist, int maxDist) {
            this.knowledge = knowledge;
            this.days = days;
            this.minDist = minDist;
            this.maxDist = maxDist;
        }
    }

    public enum Intent { WATCH, CREEP, AMBUSH, STARE, WITHDRAW, ATTACK }

    /** Advances by at most one stage per call, needs both knowledge and time, never regresses. */
    public static Stage progress(Stage now, Profile p, double pace) {
        if (now == Stage.HUNT) return now;
        Stage next = Stage.values()[now.ordinal() + 1];
        double days = p.observedTicks * pace / Profile.TICKS_PER_DAY;
        int knowledge = (int) Math.min(100, p.knowledge() * Math.max(1, Math.sqrt(pace)));
        return days >= next.days && knowledge >= next.knowledge ? next : now;
    }

    public static final class Situation {
        public double distance;
        public boolean seen;          // any player is looking right at it
        public boolean subjectSees;   // the subject specifically
        public boolean dark, underground, night, playerStill, alone;
        public double healthFraction = 1;
        public boolean canPredict;
        public boolean provoked;      // the subject has hurt it recently
    }

    private Intent intent = Intent.WATCH;
    private int held;          // ticks spent in the current intent
    private int stareLimit;
    private int lieLow;        // caution left over after being caught
    private double nerve;      // builds while unnoticed, spent on approaching and attacking
    private final Random random;

    public Mind(Random random) { this.random = random; }

    public Intent intent() { return intent; }

    public double nerve() { return nerve; }

    public boolean lyingLow() { return lieLow > 0; }

    /** Called every {@code dt} ticks. */
    public Intent decide(Situation s, Stage stage, Profile p, int dt) {
        held += dt;
        lieLow = Math.max(0, lieLow - dt);

        // Opportunity, not a timer: it grows faster when the player is vulnerable.
        if (!s.seen) {
            double gain = 0.0008;
            if (s.dark) gain += 0.0006;
            if (s.underground) gain += 0.0004;
            if (s.night) gain += 0.0004;
            if (s.alone) gain += 0.0006;
            if (s.playerStill) gain += 0.0005;
            if (s.healthFraction < 0.5) gain += 0.001;
            nerve = Math.min(1, nerve + gain * dt * (1 + stage.ordinal() * 0.35));
        } else {
            nerve = Math.max(0, nerve - 0.004 * dt);
        }

        if (s.provoked && (stage.ordinal() >= Stage.SHADOW.ordinal() || s.distance < 6)) {
            return change(Intent.ATTACK);
        }

        if (intent == Intent.ATTACK) {
            // Before the hunt it only defends itself, then leaves.
            boolean keep = stage == Stage.HUNT ? s.distance < 40 : s.provoked;
            return keep ? intent : change(Intent.WITHDRAW);
        }

        if (stage == Stage.HUNT && s.distance < 14 && s.alone && nerve > (s.seen ? 0.35 : 0.6)) {
            return change(Intent.ATTACK);
        }

        if (s.seen) {
            if (intent != Intent.STARE && intent != Intent.WITHDRAW) {
                // Early on it vanishes almost at once; later it holds your gaze.
                stareLimit = 15 + stage.ordinal() * 25 + random.nextInt(20 + stage.ordinal() * 20);
                return change(Intent.STARE);
            }
            if (intent == Intent.STARE && held >= stareLimit) return change(Intent.WITHDRAW);
            return intent;
        }

        if (intent == Intent.STARE) {
            // They looked away. Cautious early, opportunistic late.
            if (stage.ordinal() >= Stage.INTIMATE.ordinal() && !approachWasPunished(p)) return change(Intent.CREEP);
            return change(Intent.WITHDRAW);
        }

        if (intent == Intent.WITHDRAW) {
            if (held < 60 && s.distance < stage.maxDist) return intent;
            lieLow = 200 + random.nextInt(600) - stage.ordinal() * 40;
            return change(Intent.WATCH);
        }

        if (lieLow > 0) return change(Intent.WATCH);

        if (s.canPredict && stage.ordinal() >= Stage.SHADOW.ordinal() && !s.playerStill
                && random.nextDouble() < 0.01 * dt / 10.0) {
            return change(Intent.AMBUSH);
        }
        if (intent == Intent.AMBUSH && held < 400 && s.distance > stage.minDist * 0.6) return intent;

        double need = 0.5 - stage.ordinal() * 0.08;
        if (s.distance > stage.maxDist || (nerve > need && s.distance > stage.minDist)) return change(Intent.CREEP);
        return change(Intent.WATCH);
    }

    /** Called when it is spotted, so it spends the nerve it built up. */
    public void spotted() { nerve *= 0.4; }

    static boolean approachWasPunished(Profile p) {
        return p.reactions[Profile.Reaction.ATTACKED.ordinal()] > p.reactions[Profile.Reaction.FLED.ordinal()];
    }

    private Intent change(Intent next) {
        if (next != intent) {
            intent = next;
            held = 0;
        }
        return intent;
    }
}
