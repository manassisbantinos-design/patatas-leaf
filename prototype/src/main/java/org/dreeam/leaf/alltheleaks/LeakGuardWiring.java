// Patatas Leaf prototype — AllTheLeaks wiring glue (MIT idea, own
// code). Pure Java, no NMS imports, default off = stock Leaf.
// Registry of clear-on-unload/stop hooks + bounded pool policy +
// soak sampler state. Wiring sites (draft patches/0008): Leaf
// NodeEvaluatorCache return pool (unbounded deque per feature ->
// cap when enabled), world-unload/server-stop clear hooks.
package org.dreeam.leaf.alltheleaks;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class LeakGuardWiring {
    private LeakGuardWiring() {}

    // --- clear hooks -------------------------------------------------
    private static final List<Runnable> CLEAR_HOOKS = new CopyOnWriteArrayList<>();

    /** Register a cache-clear hook (idempotent by identity). */
    public static void registerClearHook(Runnable hook) {
        if (hook != null && !CLEAR_HOOKS.contains(hook)) CLEAR_HOOKS.add(hook);
    }

    /** Fire hooks on world unload/stop; no-op when guard off. */
    public static int onUnloadOrStop(boolean worldUnloading) {
        if (!LeakGuardConfig.clearOnUnload(LeakGuardConfig.enabled(), worldUnloading)) return 0;
        int fired = 0;
        for (Runnable hook : CLEAR_HOOKS) {
            try { hook.run(); fired++; } catch (Throwable ignored) { /* never break unload */ }
        }
        return fired;
    }

    // --- bounded pool policy ----------------------------------------
    /** Max pooled objects per key: cap MB / approx entry KB, clamped. */
    public static int poolCapPerKey(long maxHeapMb, long entryKb) {
        if (entryKb < 1) throw new IllegalArgumentException("entryKb<1");
        long cap = LeakGuardConfig.cacheCapMb(maxHeapMb) * 1024 / entryKb;
        return (int) Math.max(8, Math.min(4096, cap));
    }

    /** Keep a returned pooled object only under cap (or guard off). */
    public static boolean keepPooled(int currentSize, long maxHeapMb, long entryKb) {
        if (!LeakGuardConfig.enabled()) return true; // stock: unbounded
        return currentSize < poolCapPerKey(maxHeapMb, entryKb);
    }

    // --- soak sampler ------------------------------------------------
    private static volatile long soakStartMb = -1;
    private static volatile long soakStartMillis = 0;

    /** Record post-warm-up baseline once; returns suspect verdict. */
    /** Drop the soak baseline (toggle/reset); next sample re-baselines. */
    public static void resetSoakBaseline() {
        soakStartMb = -1; soakStartMillis = 0;
    }

    public static boolean sampleSoak(long usedMb, long nowMillis) {
        if (!LeakGuardConfig.enabled()) { resetSoakBaseline(); return false; }
        if (soakStartMb < 0) { soakStartMb = usedMb; soakStartMillis = nowMillis; return false; }
        double hours = (nowMillis - soakStartMillis) / 3_600_000.0;
        return LeakGuardConfig.leakSuspect(soakStartMb, usedMb, hours);
    }

    public static void resetForTests() {
        CLEAR_HOOKS.clear(); resetSoakBaseline();
    }
}
