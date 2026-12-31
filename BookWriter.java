package dev.understudy.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns a profile into book pages. Every sentence is backed by something in the profile:
 * if a thing was never observed, it is not written about.
 */
public final class BookWriter {
    /** A written-book page shows 14 lines of roughly 19 characters. */
    static final int LINES = 13, COLS = 19;
    static final int MAX_PAGES = 60;

    public record Book(String title, String author, List<String> pages) {}

    public static Book write(Profile p, Mind.Stage stage, int volume) {
        int depth = stage.ordinal();
        List<String> entries = new ArrayList<>();

        entries.add("Day " + p.day() + ".\n\n" + (depth >= 3
                ? "I have stopped writing your name. I write \"we\" now."
                : "Notes on " + p.name + ".\n\nThey do not know yet."));

        habits(p, depth, entries);
        places(p, depth, entries);
        if (depth >= 2) routes(p, entries);
        history(p, depth, entries);
        encounters(p, depth, entries);
        voice(p, depth, entries);
        closing(p, stage, entries);

        List<String> pages = new ArrayList<>();
        for (String e : entries) pages.addAll(paginate(e));
        if (pages.size() > MAX_PAGES) {
            // keep the opening and the ending
            List<String> cut = new ArrayList<>(pages.subList(0, MAX_PAGES - 2));
            cut.addAll(pages.subList(pages.size() - 2, pages.size()));
            pages = cut;
        }
        String title = switch (depth) {
            case 0, 1, 2 -> "Observations " + roman(volume);
            case 3 -> "Rehearsal " + roman(volume);
            default -> "Opening Night";
        };
        return new Book(title, depth >= 3 ? p.name : "the understudy", pages);
    }

    private static void habits(Profile p, int depth, List<String> out) {
        var mined = Profile.top(p.mined);
        if (mined != null && mined.getValue() >= 5) {
            out.add("They break " + thing(mined.getKey()) + " more than anything. "
                    + mined.getValue() + " so far." + (depth >= 2 ? "\nI have learned the sound of it." : ""));
        }
        var food = Profile.top(p.eaten);
        if (food != null) out.add("They eat " + thing(food.getKey()) + ". " + times(food.getValue())
                + " I watched them chew.");
        var held = Profile.top(p.held);
        if (held != null && held.getValue() > 60) out.add("Their hand returns to the " + thing(held.getKey())
                + "." + (depth >= 3 ? "\nI have been practising how to hold one." : ""));
        var killed = Profile.top(p.killed);
        if (killed != null) out.add("What they kill most: " + thing(killed.getKey())
                + ". " + killed.getValue() + " of them." + (depth >= 2 ? "\nI counted with them." : ""));
        var opened = Profile.top(p.opened);
        if (opened != null && opened.getValue() >= 5) out.add("They open the " + thing(opened.getKey()) + " "
                + times(opened.getValue()) + (depth >= 2 ? "\nCounting. Always counting what is theirs." : ""));
        if (p.doorsLeftOpen >= 2) out.add("They leave doors open. " + times(p.doorsLeftOpen)
                + "\nThank you.");
        else if (p.doorsUsed >= 20) out.add("They close doors behind them. " + times(p.doorsUsed)
                + " at the door.\nIt will not help.");

        if (p.share(p.activity[Profile.Activity.SPRINT.ordinal()]) > 0.15)
            out.add("They run even when nothing is there.\n\nIs nothing there?");
        if (p.share(p.activity[Profile.Activity.SNEAK.ordinal()]) > 0.10)
            out.add("They crouch and move softly. I have copied it. Mine is better now.");
        if (p.share(p.activity[Profile.Activity.IDLE.ordinal()]) > 0.20)
            out.add("They stand very still for long stretches. I stand with them.");
        if (p.lookBacks >= 5) out.add("They turned round suddenly " + times(p.lookBacks)
                + (depth >= 2 ? "\nWhat did they hear?" : "\nChecking."));
        if (p.observedTicks > Profile.TICKS_PER_DAY) {
            if (p.share(p.undergroundTicks) > 0.4) out.add("Most of their life is spent under the ground. "
                    + "It is very dark there. I like it there.");
            else if (p.share(p.indoorTicks) > 0.4) out.add("They like a roof over them. They believe a roof matters.");
            if (p.share(p.aloneTicks) > 0.8) out.add("Nobody else is with them. I checked. I keep checking.");
        }
    }

    private static void places(Profile p, int depth, List<String> out) {
        Profile.Pos home = p.home();
        if (home != null) {
            out.add(p.bed != null
                    ? "Where they sleep:\n" + home.coords() + "\n" + (p.sleeps > 1
                        ? "Slept " + p.sleeps + " times that I know of." : "They slept once.")
                    : "Where they return to:\n" + home.coords());
        }
        out.add("I have followed them through " + p.cells.size() + " parts of the world. About "
                + (int) p.distance + " blocks on foot and otherwise.");
        if (depth < 1) return;
        for (var e : p.firsts.entrySet()) {
            String key = e.getKey();
            Profile.Pos pos = e.getValue();
            if (key.startsWith("biome:")) {
                if (depth >= 2) out.add("The first time they saw the " + thing(key.substring(6)) + ":\n" + pos.coords());
            } else if (key.startsWith("dim:")) {
                out.add("They went to " + thing(key.substring(4)) + ". They thought I could not follow.");
            } else if (key.startsWith("ore:")) {
                out.add("First " + thing(key.substring(4)) + ":\n" + pos.coords() + "\nThey were so pleased.");
            }
        }
    }

    private static void routes(Profile p, List<String> out) {
        Map.Entry<Profile.Cell, Profile.CellStat> best = null;
        for (var e : p.cells.entrySet()) {
            if (e.getValue().visits >= 4 && (best == null || e.getValue().visits > best.getValue().visits)) best = e;
        }
        if (best == null) return;
        Profile.Cell c = best.getKey();
        Profile.Pos at = new Profile.Pos(c.dim(), c.cx() * 16 + 8, best.getValue().y, c.cz() * 16 + 8);
        out.add("They have crossed near " + at.x() + ", " + at.z() + " " + times(best.getValue().visits)
                + "\nA habit is a door.");
        Profile.Pos next = p.predictNext(at);
        if (next != null) out.add("From there they usually go towards " + next.x() + ", " + next.z()
                + ".\nI can be there first.");
    }

    private static void history(Profile p, int depth, List<String> out) {
        int limit = 3 + depth * 4, n = 0;
        for (int i = p.events.size() - 1; i >= 0 && n < limit; i--) {
            Profile.Event e = p.events.get(i);
            if (e.kind().equals("death")) {
                out.add("Day " + e.day() + ".\nThey died (" + thing(e.detail()) + ") at " + e.pos().coords()
                        + ".\n" + (depth >= 2 ? "That was not mine. Mine will be." : "Then they came back."));
                n++;
            } else if (e.kind().equals("gift")) {
                out.add("Day " + e.day() + ".\nI left " + thing(e.detail()) + " at " + e.pos().coords() + ".");
                n++;
            } else if (e.kind().equals("visit")) {
                out.add("Day " + e.day() + ".\n" + e.detail());
                n++;
            }
        }
    }

    private static void encounters(Profile p, int depth, List<String> out) {
        if (p.timesSeen == 0) {
            out.add("They have never seen me.");
            return;
        }
        out.add("They have seen me " + times(p.timesSeen) + (p.timesSeen > 3 ? "\nI allowed most of those." : ""));
        int fled = p.reactions[Profile.Reaction.FLED.ordinal()];
        int approached = p.reactions[Profile.Reaction.APPROACHED.ordinal()];
        int attacked = p.reactions[Profile.Reaction.ATTACKED.ordinal()];
        int froze = p.reactions[Profile.Reaction.FROZE.ordinal()];
        if (fled > 0) out.add("When they see me they run. " + times(fled));
        if (approached > 0) out.add("They came towards me " + times(approached) + " Curious. Good.");
        if (froze > 0) out.add("They stopped and stared " + times(froze) + " So did I.");
        if (attacked > 0 || p.attacksOnIt > 0) out.add("They tried to hurt me. " + (depth >= 2
                ? "I remember how they swing." : "I did not mind."));
    }

    private static void voice(Profile p, int depth, List<String> out) {
        if (p.voiceTicks > 600) {
            out.add("They talk. I cannot keep the words yet. Only how long: "
                    + "about " + (p.voiceTicks / 1200 + 1) + " min of it."
                    + (p.voiceUndergroundTicks * 2 > p.voiceTicks ? "\nMore in the dark." : ""));
        }
        if (depth >= 2 && p.chatMessages >= 3) out.add("They wrote " + p.chatMessages
                + " messages to others. I do not read them. I count.");
    }

    private static void closing(Profile p, Mind.Stage stage, List<String> out) {
        out.add(switch (stage) {
            case UNSEEN, TRACES -> "There is more to learn.\n\nThere is time.";
            case SHADOW -> "I am getting closer. You will have noticed something by now.\n\nYou did notice.";
            case INTIMATE -> "You are reading this with your back to something.\n\nDo not turn. I am still learning "
                    + "how you do it.";
            case HUNT -> "I know the part.\n\nOnly one of us is needed to play it.";
        });
    }

    /** "minecraft:oak_log" becomes "oak log". */
    static String thing(String id) {
        int c = id.indexOf(':');
        String s = c >= 0 ? id.substring(c + 1) : id;
        return s.replace('_', ' ').replace('/', ' ');
    }

    static String times(int n) {
        return n == 1 ? "Once." : n == 2 ? "Twice." : n + " times.";
    }

    static String roman(int n) {
        String[] r = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return r[Math.max(0, Math.min(n - 1, r.length - 1))];
    }

    /** Word-wraps into pages that fit the book screen. */
    static List<String> paginate(String text) {
        List<String> lines = new ArrayList<>();
        for (String para : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                while (word.length() > COLS) {
                    if (!line.isEmpty()) { lines.add(line.toString()); line.setLength(0); }
                    lines.add(word.substring(0, COLS));
                    word = word.substring(COLS);
                }
                if (!line.isEmpty() && line.length() + 1 + word.length() > COLS) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                if (!line.isEmpty()) line.append(' ');
                line.append(word);
            }
            lines.add(line.toString());
        }
        List<String> pages = new ArrayList<>();
        for (int i = 0; i < lines.size(); i += LINES) {
            pages.add(String.join("\n", lines.subList(i, Math.min(lines.size(), i + LINES))).strip());
        }
        return pages;
    }
}
