// Patatas Leaf prototype — Krypton (LGPL-3.0-only upstream) network
// delta, server subset only. Wired in CI via
// scripts/apply-krypton-nms.py (PLAY-only handler install,
// default off = never installed); policy here stays unit-tested. Paper/Leaf already carry most
// of Krypton (Velocity/Paper lineage); this is only the missing
// flush-consolidation + compression-threshold policy. Native
// libdeflate/cipher need Android ARM64 bionic builds — optional,
// later; Java fallback first. Default off = stock Leaf behaviour.
package org.dreeam.leaf.krypton;

/** Flush-consolidation + compression policy for small ARM phones. */
public final class KryptonConfig {
    public static final String KEY = "performance.krypton";
    public static final boolean DEFAULT_ENABLED = false;
    /** Batch small packets until this many bytes are queued. */
    public static final int DEFAULT_FLUSH_BYTES = 8192;
    /** ...or this long since first queued packet (latency cap). */
    public static final long DEFAULT_FLUSH_DELAY_MS = 2;
    /** Compress only at/above this size (below: CPU > wire saving). */
    public static final int DEFAULT_COMPRESSION_THRESHOLD = 256;

    private static volatile boolean enabled = DEFAULT_ENABLED;
    private KryptonConfig() {}

    public static boolean enabled() { return enabled; }
    public static void setEnabled(boolean v) {
        enabled = v;
        System.out.println("[PatatasLeaf] Krypton network " + (v ? "on" : "off")
            + " (" + KEY + "=" + v + ")");
    }
    public static void resetForTests() { enabled = DEFAULT_ENABLED; }

    /**
     * Flush now? Consolidate small packets (fewer syscalls/Netty
     * flushes), but never hold past the latency cap, and always flush
     * a single large packet immediately. Disabled = always flush
     * (stock behaviour, rollback).
     */
    public static boolean shouldFlush(boolean on, int queuedBytes,
                                      int packetBytes, long queuedMs) {
        if (!on) return true;
        // Zero-byte/control packets are never held (mirrors the
        // consolidator: queuedBytes would stay 0, so no timer could
        // drain them); negative sizes are invalid, flush is safe.
        if (packetBytes <= 0) return true;
        // Subtraction form avoids int overflow on huge packetBytes.
        if (packetBytes >= DEFAULT_FLUSH_BYTES - queuedBytes) return true;
        return queuedMs >= DEFAULT_FLUSH_DELAY_MS;
    }

    /** Compress this packet? Only when on and big enough to pay off. */
    public static boolean shouldCompress(boolean on, int packetBytes) {
        return on && packetBytes >= DEFAULT_COMPRESSION_THRESHOLD;
    }

    /** VarInt encoded size in bytes (1..5), for packet-size estimates. */
    public static int varIntSize(int value) {
        int v = value;
        int size = 1;
        while ((v & ~0x7F) != 0) { v >>>= 7; size++; }
        return size;
    }
}
