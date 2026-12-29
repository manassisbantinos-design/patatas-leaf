package org.dreeam.leaf.alltheleaks;
import java.util.concurrent.atomic.AtomicInteger;
public final class LeakGuardWiringTest {
    public static void main(String[] a) {
        LeakGuardConfig.resetForTests(); LeakGuardWiring.resetForTests();
        AtomicInteger fired = new AtomicInteger();
        Runnable hook = fired::incrementAndGet;
        LeakGuardWiring.registerClearHook(hook);
        LeakGuardWiring.registerClearHook(hook); // dup ignored
        LeakGuardWiring.registerClearHook(() -> { throw new RuntimeException("boom"); });
        // off: no clear, unbounded pool, no soak verdict
        eq(0, LeakGuardWiring.onUnloadOrStop(true));
        if (!LeakGuardWiring.keepPooled(999_999, 700, 64)) throw new AssertionError("off unbounded");
        if (LeakGuardWiring.sampleSoak(335, 0)) throw new AssertionError("off soak");
        // on
        LeakGuardConfig.setEnabled(true);
        eq(0, LeakGuardWiring.onUnloadOrStop(false)); // not unloading
        eq(1, LeakGuardWiring.onUnloadOrStop(true));  // hook fired, thrower isolated
        eq(1, fired.get());
        // pool cap: 700MB heap -> 21MB cap; 64KB entries -> 336/key
        eq(336, LeakGuardWiring.poolCapPerKey(700, 64));
        eq(8, LeakGuardWiring.poolCapPerKey(64, 4096));      // clamp low
        eq(4096, LeakGuardWiring.poolCapPerKey(8192, 1));    // clamp high
        if (!LeakGuardWiring.keepPooled(335, 700, 64)) throw new AssertionError("under cap");
        if (LeakGuardWiring.keepPooled(336, 700, 64)) throw new AssertionError("at cap drop");
        // soak: baseline then +165MB/24h = suspect; stable = not
        if (LeakGuardWiring.sampleSoak(335, 0)) throw new AssertionError("baseline");
        if (!LeakGuardWiring.sampleSoak(500, 24L * 3_600_000)) throw new AssertionError("leak suspect");
        LeakGuardWiring.resetForTests();
        LeakGuardWiring.sampleSoak(335, 0);
        if (LeakGuardWiring.sampleSoak(360, 24L * 3_600_000)) throw new AssertionError("stable");
        // toggle off->on restarts soak: growth while off must not be
        // blamed on the old baseline (335@0h -> 500@24h would read
        // 6.9MB/h suspect); first sample after re-enable re-baselines
        LeakGuardWiring.resetForTests();
        LeakGuardWiring.sampleSoak(335, 0);
        LeakGuardConfig.setEnabled(false);
        LeakGuardConfig.setEnabled(true);
        if (LeakGuardWiring.sampleSoak(500, 24L * 3_600_000)) throw new AssertionError("stale baseline after toggle");
        if (!LeakGuardWiring.sampleSoak(700, 48L * 3_600_000)) throw new AssertionError("suspect vs new baseline");
        LeakGuardConfig.resetForTests(); LeakGuardWiring.resetForTests();
        System.out.println("LeakGuardWiringTest OK");
    }
    static void eq(long e, long g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
