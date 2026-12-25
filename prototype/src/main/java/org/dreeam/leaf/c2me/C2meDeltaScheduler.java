// Patatas Leaf prototype — C2ME delta: per-chunk parallel worldgen
// stage scheduler, NOT wired into Moonrise. Design rule that makes
// the delta safe to ever wire: workers compute sections in parallel,
// results merge strictly in section order, so output (and seed
// parity hash) is identical to serial generation regardless of
// worker count or completion order. Audit: C2ME-MOONRISE-AUDIT.md.
package org.dreeam.leaf.c2me;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class C2meDeltaScheduler {
    private C2meDeltaScheduler() {}

    /** One worldgen section task; must be pure/deterministic. */
    public interface SectionTask {
        long compute(int sectionIndex);
    }

    /**
     * Run sectionCount tasks across workers, return results in
     * section order. workers<=1 = serial path (baseline parity).
     * Any task failure aborts the whole chunk: no partial merge,
     * caller falls back to serial/Moonrise path.
     */
    public static long[] runSections(int sectionCount, int workers,
                                     SectionTask task) {
        if (sectionCount < 0) throw new IllegalArgumentException("sectionCount<0");
        long[] out = new long[sectionCount];
        if (workers <= 1 || sectionCount <= 1) {
            for (int i = 0; i < sectionCount; i++) out[i] = task.compute(i);
            return out;
        }
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.min(workers, sectionCount));
        try {
            List<Future<Long>> futures = new ArrayList<>(sectionCount);
            for (int i = 0; i < sectionCount; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> task.compute(idx)));
            }
            for (int i = 0; i < sectionCount; i++) {
                out[i] = futures.get(i).get(); // merge in order, always
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("C2ME delta interrupted, chunk aborted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("C2ME delta section failed, chunk aborted",
                    e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    /** Seed-parity hash over merged sections (order-sensitive). */
    public static long parityHash(long[] sections) {
        long h = 0xcbf29ce484222325L; // FNV-1a offset basis
        for (long v : sections) {
            for (int shift = 0; shift < 64; shift += 8) {
                h ^= (v >>> shift) & 0xffL;
                h *= 0x100000001b3L;
            }
        }
        return h;
    }
}
