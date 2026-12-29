package org.dreeam.leaf.modernfix;
import java.util.concurrent.atomic.AtomicInteger;
public final class ModernFixWiringTest {
    public static void main(String[] a) {
        ModernFixConfig.resetForTests(); ModernFixWiring.resetForTests();
        AtomicInteger ran = new AtomicInteger();
        // off: never defer, caller runs inline
        if (ModernFixWiring.defer("x", ran::incrementAndGet, 700))
            throw new AssertionError("off defer");
        ModernFixConfig.setEnabled(true);
        // on + phone heap: defer, FIFO after Done, failure isolated
        if (!ModernFixWiring.defer("a", ran::incrementAndGet, 700))
            throw new AssertionError("defer a");
        if (!ModernFixWiring.defer("bad", () -> { throw new RuntimeException("boom"); }, 700))
            throw new AssertionError("defer bad");
        if (!ModernFixWiring.defer("b", ran::incrementAndGet, 700))
            throw new AssertionError("defer b");
        if (ModernFixWiring.defer("big", ran::incrementAndGet, 4096))
            throw new AssertionError("big heap no defer");
        if (ran.get() != 0) throw new AssertionError("ran early");
        if (ModernFixWiring.runDeferred() != 2) throw new AssertionError("ran count");
        if (ran.get() != 2 || ModernFixWiring.deferredCount() != 0)
            throw new AssertionError("queue drained");
        // reload cache: cap 35MB @700MB heap, LRU evict, oversize rejected
        ModernFixWiring.ReloadCache<String> c = new ModernFixWiring.ReloadCache<>(700);
        long mb = 1024L * 1024L;
        c.put("k1", "v1", 20 * mb); c.put("k2", "v2", 20 * mb);
        if (c.get("k1") != null) throw new AssertionError("k1 evicted");
        if (!"v2".equals(c.get("k2")) || c.bytes() > c.capBytes())
            throw new AssertionError("cap held");
        c.put("huge", "x", 100 * mb);
        if (c.get("huge") != null) throw new AssertionError("oversize cached");
        // oversize update of a cached key must evict the stale entry,
        // not keep serving it; negative size must not corrupt accounting
        c.put("k2", "v2-oversize", 100 * mb);
        if (c.get("k2") != null || c.bytes() != 0)
            throw new AssertionError("oversize replace left stale entry");
        boolean rejected = false;
        try { c.put("neg", "x", -mb); }
        catch (IllegalArgumentException e) { rejected = true; }
        if (!rejected || c.get("neg") != null || c.bytes() != 0)
            throw new AssertionError("negative size accepted");
        // trim hooks: only below 15% free, only when on
        AtomicInteger trims = new AtomicInteger();
        ModernFixWiring.registerTrimHook(trims::incrementAndGet);
        if (ModernFixWiring.trimIfNeeded(350, 700)) throw new AssertionError("trim ok heap");
        if (!ModernFixWiring.trimIfNeeded(70, 700) || trims.get() != 1)
            throw new AssertionError("trim low heap");
        ModernFixConfig.setEnabled(false);
        if (ModernFixWiring.trimIfNeeded(0, 700)) throw new AssertionError("off trim");
        // NMS entry points: off = onServerDone no-op, queue untouched
        ModernFixWiring.onServerDone();
        if (ModernFixWiring.trimIfNeeded()) throw new AssertionError("off trim live");
        if (ModernFixWiring.maxHeapMb() <= 0 || ModernFixWiring.freeHeapMb() < 0)
            throw new AssertionError("heap read");
        ModernFixConfig.setEnabled(true);
        AtomicInteger doneRan = new AtomicInteger();
        // defer live-heap overload: defers only if this JVM heap <=1GB;
        // either way onServerDone must not throw and must drain queue
        ModernFixWiring.defer("done", doneRan::incrementAndGet);
        ModernFixWiring.onServerDone();
        if (ModernFixWiring.deferredCount() != 0)
            throw new AssertionError("done drains");
        // Regression: defer accepted while on, toggled off before
        // Done — onServerDone must still drain it (caller skipped
        // the inline run), not drop it / leak the queue.
        AtomicInteger toggledRan = new AtomicInteger();
        if (!ModernFixWiring.defer("toggled", toggledRan::incrementAndGet, 700))
            throw new AssertionError("defer toggled");
        ModernFixConfig.setEnabled(false);
        ModernFixWiring.onServerDone();
        if (toggledRan.get() != 1 || ModernFixWiring.deferredCount() != 0)
            throw new AssertionError("off-before-Done dropped deferred task");
        ModernFixConfig.resetForTests(); ModernFixWiring.resetForTests();
        System.out.println("ModernFixWiringTest OK");
    }
}
