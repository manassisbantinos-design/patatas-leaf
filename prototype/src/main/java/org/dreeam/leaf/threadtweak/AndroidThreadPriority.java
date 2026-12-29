// Patatas Leaf prototype — ThreadTweak Android thread priorities.
// Pure plan + best-effort applier. javaPriority(BACKGROUND) IS wired
// in CI by scripts/apply-core-wiring.py into the Folia async executor
// (ExecutorFactory), gated on ThreadTweak.enabled &&
// androidPriorities, both default false (stock NORM_PRIORITY - 1).
// The nice-value applier (applyToCurrentThread/factory/affinityMask)
// has NO production caller yet. No gain proven.
//
// Why: on a phone the main tick thread fights chunk/worldgen workers
// for the same 8 cores (Kirin 710: 4xA73 + 4xA53). Java
// Thread.setPriority maps weakly on Android; the real lever is the
// Linux nice value via android.os.Process.setThreadPriority(nice),
// where LOWER nice = MORE favourable:
//   THREAD_PRIORITY_FOREGROUND  = -2  (apps may be clamped to 0)
//   THREAD_PRIORITY_DEFAULT     =  0
//   THREAD_PRIORITY_BACKGROUND  = 10
//   THREAD_PRIORITY_LOWEST      = 19
// Lowering a thread (raising its nice) is always allowed for own
// threads; raising main tick below 0 may be clamped by the system —
// the applier reports what actually happened, never throws, and the
// A/B gate (MSPT p95 on Kirin 710) decides if this stays.
// Gain est. TPS +0-5%, can hurt (starved chunk gen = pop-in).
package org.dreeam.leaf.threadtweak;

import java.lang.reflect.Method;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public final class AndroidThreadPriority {
    private AndroidThreadPriority() {}

    public enum Role {
        MAIN_TICK,     // 50ms tick budget, protect first
        NETTY,         // packet encode/decode, latency-sensitive
        CHUNK_WORKER,  // Moonrise chunk load/gen pipeline
        WORLDGEN,      // noise/surface, throughput not latency
        IO,            // region file / autosave
        BACKGROUND     // backups, stats, misc async
    }

    public enum ApplyResult {
        ANDROID_NICE_SET,     // Process.setThreadPriority accepted
        JAVA_PRIORITY_ONLY,   // no android.os.Process (desktop/CI)
        CLAMPED_OR_FAILED     // set but read-back differs / threw
    }

    /** Android nice value per role. Main/netty favourable, rest yield. */
    public static int androidNice(Role role) {
        return switch (role) {
            case MAIN_TICK -> -2;    // THREAD_PRIORITY_FOREGROUND
            case NETTY -> -1;        // MORE_FAVORABLE
            case CHUNK_WORKER -> 1;  // LESS_FAVORABLE: yield to tick
            case WORLDGEN -> 5;
            case IO -> 5;            // not 10: chunk-load latency matters
            case BACKGROUND -> 10;   // THREAD_PRIORITY_BACKGROUND
        };
    }

    /** Fallback java.lang.Thread priority (1..10) per role. */
    public static int javaPriority(Role role) {
        return switch (role) {
            case MAIN_TICK -> Thread.MAX_PRIORITY;      // 10
            case NETTY -> Thread.MAX_PRIORITY - 1;      // 9
            case CHUNK_WORKER -> Thread.NORM_PRIORITY;  // 5
            case WORLDGEN, IO -> Thread.NORM_PRIORITY - 2; // 3
            case BACKGROUND -> Thread.MIN_PRIORITY + 1;  // 2
        };
    }

    /**
     * Suggested CPU affinity mask, or 0 = no affinity (let scheduler
     * decide). Only meaningful when caller KNOWS the big-core count
     * (topology varies; never guess). Main+netty prefer big cores,
     * background prefers little cores, workers use everything.
     * Bit i = cpu i; big cores assumed to be the LAST bigCores ids
     * (common on Kirin/Snapdragon, verify per device before use).
     */
    public static long affinityMask(Role role, int cores, int bigCores) {
        if (cores < 1 || bigCores < 0 || bigCores > cores) {
            throw new IllegalArgumentException("cores/bigCores");
        }
        if (bigCores == 0 || bigCores == cores) return 0L; // homogeneous
        // A long mask cannot name cpu >= 64, and 1L << cores wraps
        // mod 64 in Java, yielding a wrong (non-zero) mask. No
        // affinity beats pinning to the wrong cores.
        if (cores > 64) return 0L;
        long all = cores == 64 ? -1L : (1L << cores) - 1;
        long big = all & (~0L << (cores - bigCores));
        long little = all & ~big;
        return switch (role) {
            case MAIN_TICK, NETTY -> big;
            case BACKGROUND, IO -> little;
            case CHUNK_WORKER, WORLDGEN -> 0L;
        };
    }

    /**
     * Apply role priority to the CALLING thread. Best effort:
     * reflective android.os.Process.setThreadPriority(nice) when the
     * Android runtime is present (PatatasMC in-process JVM), else
     * java priority only. Read-back verifies clamping. Never throws.
     */
    public static ApplyResult applyToCurrentThread(Role role) {
        Thread.currentThread().setPriority(javaPriority(role));
        try {
            Class<?> process = Class.forName("android.os.Process");
            Method set = process.getMethod("setThreadPriority", int.class);
            set.invoke(null, androidNice(role));
            Method myTid = process.getMethod("myTid");
            Method get = process.getMethod("getThreadPriority", int.class);
            int actual = (Integer) get.invoke(null, myTid.invoke(null));
            return actual == androidNice(role)
                    ? ApplyResult.ANDROID_NICE_SET
                    : ApplyResult.CLAMPED_OR_FAILED;
        } catch (ClassNotFoundException e) {
            return ApplyResult.JAVA_PRIORITY_ONLY;
        } catch (Throwable e) {
            return ApplyResult.CLAMPED_OR_FAILED;
        }
    }

    /** ThreadFactory that stamps role priority on each new thread. */
    public static ThreadFactory factory(Role role, String prefix) {
        AtomicInteger seq = new AtomicInteger();
        return runnable -> {
            Thread t = new Thread(() -> {
                applyToCurrentThread(role);
                runnable.run();
            }, prefix + "-" + seq.incrementAndGet());
            t.setPriority(javaPriority(role));
            t.setDaemon(true);
            return t;
        };
    }
}
