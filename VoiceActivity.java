package dev.understudy.compat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** How much each player has spoken since last asked. No audio is read or kept. Safe without Simple Voice Chat. */
public final class VoiceActivity {
    private static final Map<UUID, AtomicInteger> PACKETS = new ConcurrentHashMap<>();

    static void heard(UUID player) {
        PACKETS.computeIfAbsent(player, k -> new AtomicInteger()).incrementAndGet();
    }

    public static int drain(UUID player) {
        AtomicInteger n = PACKETS.get(player);
        return n == null ? 0 : n.getAndSet(0);
    }
}
