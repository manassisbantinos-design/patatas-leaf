package org.dreeam.leaf.threadtweak;

import org.dreeam.leaf.threadtweak.AndroidThreadPriority.Role;

public final class ThreadTweakTest {
    public static void main(String[] a) throws Exception {
        assertEq(7, ThreadTweakConfig.workers(8, 0));
        assertEq(1, ThreadTweakConfig.workers(1, 0));
        assertEq(4, ThreadTweakConfig.workers(8, 4));
        assertEq(8, ThreadTweakConfig.workers(8, 99));
        if (!ThreadTweakConfig.boostMainPriority(8, 8)) throw new AssertionError("boost");
        if (ThreadTweakConfig.boostMainPriority(8, 7)) throw new AssertionError("no boost");

        // Android nice: strictly less favourable as role urgency drops,
        // main at FOREGROUND(-2), background at BACKGROUND(10).
        assertEq(-2, AndroidThreadPriority.androidNice(Role.MAIN_TICK));
        assertEq(-1, AndroidThreadPriority.androidNice(Role.NETTY));
        assertEq(1, AndroidThreadPriority.androidNice(Role.CHUNK_WORKER));
        assertEq(5, AndroidThreadPriority.androidNice(Role.WORLDGEN));
        assertEq(5, AndroidThreadPriority.androidNice(Role.IO));
        assertEq(10, AndroidThreadPriority.androidNice(Role.BACKGROUND));
        if (!(AndroidThreadPriority.androidNice(Role.MAIN_TICK)
                < AndroidThreadPriority.androidNice(Role.CHUNK_WORKER)
                && AndroidThreadPriority.androidNice(Role.CHUNK_WORKER)
                < AndroidThreadPriority.androidNice(Role.BACKGROUND))) {
            throw new AssertionError("nice ordering");
        }
        // Java fallback priorities in [1,10], main highest.
        for (Role r : Role.values()) {
            int p = AndroidThreadPriority.javaPriority(r);
            if (p < Thread.MIN_PRIORITY || p > Thread.MAX_PRIORITY) {
                throw new AssertionError("java priority range " + r);
            }
        }
        assertEq(Thread.MAX_PRIORITY, AndroidThreadPriority.javaPriority(Role.MAIN_TICK));

        // Affinity: Kirin-710-like 4 little + 4 big (big = last ids).
        assertEq(0b11110000L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 8, 4));
        assertEq(0b11110000L, AndroidThreadPriority.affinityMask(Role.NETTY, 8, 4));
        assertEq(0b00001111L, AndroidThreadPriority.affinityMask(Role.BACKGROUND, 8, 4));
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.CHUNK_WORKER, 8, 4));
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 8, 0)); // unknown
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 8, 8)); // homogeneous
        // 64 cores exactly: top/bottom halves. >64: long mask cannot
        // name cpu>=64 (1L<<cores wraps) -> 0 = no affinity, never a
        // wrong non-zero mask.
        assertEq(0xFFFFFFFF00000000L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 64, 32));
        assertEq(0x00000000FFFFFFFFL, AndroidThreadPriority.affinityMask(Role.BACKGROUND, 64, 32));
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 100, 10));
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.BACKGROUND, 128, 64));
        // Boundary masks: cpu63 sign bit, 65 cores, absurd core count.
        assertEq(Long.MIN_VALUE, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 64, 1));
        assertEq(0x7FFFFFFFFFFFFFFFL, AndroidThreadPriority.affinityMask(Role.BACKGROUND, 64, 1));
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 65, 64));
        assertEq(0L, AndroidThreadPriority.affinityMask(Role.MAIN_TICK, Integer.MAX_VALUE, 1));
        assertEq(1L, AndroidThreadPriority.affinityMask(Role.BACKGROUND, 2, 1));
        try {
            AndroidThreadPriority.affinityMask(Role.MAIN_TICK, 8, 9);
            throw new AssertionError("bigCores>cores accepted");
        } catch (IllegalArgumentException expected) {}

        // Applier never throws; on desktop/CI = JAVA_PRIORITY_ONLY.
        var result = AndroidThreadPriority.applyToCurrentThread(Role.CHUNK_WORKER);
        if (result == null) throw new AssertionError("null result");
        assertEq(Thread.NORM_PRIORITY, Thread.currentThread().getPriority());
        Thread.currentThread().setPriority(Thread.NORM_PRIORITY);

        // Factory stamps name/priority/daemon and runs the task.
        boolean[] ran = {false};
        Thread t = AndroidThreadPriority.factory(Role.WORLDGEN, "patatas-worldgen")
                .newThread(() -> ran[0] = true);
        if (!t.getName().startsWith("patatas-worldgen-")) throw new AssertionError(t.getName());
        if (!t.isDaemon()) throw new AssertionError("daemon");
        t.start(); t.join(5000);
        if (!ran[0]) throw new AssertionError("factory task not run");

        System.out.println("ThreadTweakTest OK (android-priority=" + result + ")");
    }
    static void assertEq(long e, long g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
