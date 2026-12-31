package dev.understudy;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** config/understudy.properties */
public final class Config {
    public static double pace = 1.0;
    public static boolean evidence = true;
    public static boolean blockMarks = true;
    public static boolean listenToVoiceChat = true;
    public static int miteCount = 36;
    public static int returnsAfterDays = 0;
    public static double attackDamage = 14;

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("understudy.properties");
        Properties p = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file)) {
                    p.load(r);
                }
            }
            pace = clamp(number(p, "pace", pace), 0.1, 50);
            evidence = flag(p, "evidence", evidence);
            blockMarks = flag(p, "block_marks", blockMarks);
            listenToVoiceChat = flag(p, "listen_to_voice_chat", listenToVoiceChat);
            miteCount = (int) clamp(number(p, "mite_count", miteCount), 0, 80);
            returnsAfterDays = (int) clamp(number(p, "returns_after_days", returnsAfterDays), 0, 10000);
            attackDamage = clamp(number(p, "attack_damage", attackDamage), 0, 100);
            if (!Files.exists(file)) {
                p.setProperty("pace", Double.toString(pace));
                p.setProperty("evidence", Boolean.toString(evidence));
                p.setProperty("block_marks", Boolean.toString(blockMarks));
                p.setProperty("listen_to_voice_chat", Boolean.toString(listenToVoiceChat));
                p.setProperty("mite_count", Integer.toString(miteCount));
                p.setProperty("returns_after_days", Integer.toString(returnsAfterDays));
                p.setProperty("attack_damage", Double.toString(attackDamage));
                try (Writer w = Files.newBufferedWriter(file)) {
                    p.store(w, "The Understudy. pace: 2 = twice as fast. returns_after_days: 0 = stays dead.");
                }
            }
        } catch (IOException e) {
            UnderstudyMod.LOG.warn("Could not read or write {}", file, e);
        }
    }

    private static double number(Properties p, String key, double fallback) {
        try {
            return Double.parseDouble(p.getProperty(key, Double.toString(fallback)).trim());
        } catch (NumberFormatException e) {
            UnderstudyMod.LOG.warn("Ignoring bad number for {}", key);
            return fallback;
        }
    }

    private static boolean flag(Properties p, String key, boolean fallback) {
        return Boolean.parseBoolean(p.getProperty(key, Boolean.toString(fallback)).trim());
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
