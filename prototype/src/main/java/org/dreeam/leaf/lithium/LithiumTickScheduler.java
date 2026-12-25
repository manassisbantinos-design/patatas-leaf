// Patatas Leaf prototype — Lithium world.tick_scheduler candidate.
// Clean-room scheduled-tick queue core (no Lithium code copied;
// LGPL-3.0 attribution required if upstream code is ever ported).
// NOT wired into Leaf/NMS. Default off via LithiumAuditConfig
// .portAllowed("world.tick_scheduler", configured) — benchmark +
// parity gates must pass first (LITHIUM-BENCHMARK-PLAN.md).
//
// Idea: vanilla LevelTicks keeps one PriorityQueue ordered by
// (triggerTick, subTickOrder, insertion counter); every poll/offer
// is O(log n) with comparator + allocation churn under redstone/
// fluid load (~10k scheduled ticks/s workload in the plan).
// This core buckets by triggerTick (TreeMap<Long, bucket>), each
// bucket FIFO sorted by (priority, seq) at drain time only.
// Offer = hash/bucket append; drain touches only due buckets.
//
// PARITY CONTRACT (the real gate — redstone timing must not move):
// drain order must equal vanilla comparator order exactly:
// triggerTick asc, then priority (subTickOrder) asc, then
// insertion seq asc. Dedup: identical (posKey, typeId, triggerTick)
// already queued is rejected — ASSUMPTION, verify against generated
// LevelTicks source after applyAllPatches before wiring; if vanilla
// allows duplicates, drop dedup, keep ordering.
package org.dreeam.leaf.lithium;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

public final class LithiumTickScheduler {
    public record Tick(long posKey, int typeId, long triggerTick,
                       int priority, long seq) {}

    private record DedupKey(long posKey, int typeId, long triggerTick) {}

    private final TreeMap<Long, ArrayDeque<Tick>> buckets = new TreeMap<>();
    private final Set<DedupKey> queued = new HashSet<>();
    private long nextSeq = 0;
    private int size = 0;

    /** @return false if an identical tick is already queued (dedup). */
    public boolean offer(long posKey, int typeId, long triggerTick, int priority) {
        DedupKey key = new DedupKey(posKey, typeId, triggerTick);
        if (!queued.add(key)) return false;
        Tick t = new Tick(posKey, typeId, triggerTick, priority, nextSeq++);
        buckets.computeIfAbsent(triggerTick, k -> new ArrayDeque<>()).addLast(t);
        size++;
        return true;
    }

    public boolean hasScheduled(long posKey, int typeId, long triggerTick) {
        return queued.contains(new DedupKey(posKey, typeId, triggerTick));
    }

    /**
     * Remove and return every tick with triggerTick <= currentTick,
     * in exact vanilla order (trigger, priority, seq). maxCount caps
     * the drain (vanilla per-tick budget); leftover due ticks stay
     * queued and keep their relative order next drain.
     */
    public List<Tick> drainDue(long currentTick, int maxCount) {
        List<Tick> out = new ArrayList<>();
        while (out.size() < maxCount && !buckets.isEmpty()
                && buckets.firstKey() <= currentTick) {
            ArrayDeque<Tick> bucket = buckets.pollFirstEntry().getValue();
            List<Tick> sorted = new ArrayList<>(bucket);
            sorted.sort(Comparator.comparingInt(Tick::priority)
                    .thenComparingLong(Tick::seq));
            int take = Math.min(sorted.size(), maxCount - out.size());
            for (int i = 0; i < take; i++) {
                Tick t = sorted.get(i);
                queued.remove(new DedupKey(t.posKey(), t.typeId(), t.triggerTick()));
                out.add(t);
                size--;
            }
            if (take < sorted.size()) {
                // Budget hit mid-bucket: requeue remainder in order.
                ArrayDeque<Tick> rest = new ArrayDeque<>();
                for (int i = take; i < sorted.size(); i++) rest.addLast(sorted.get(i));
                buckets.put(sorted.get(take).triggerTick(), rest);
            }
        }
        return out;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
}
