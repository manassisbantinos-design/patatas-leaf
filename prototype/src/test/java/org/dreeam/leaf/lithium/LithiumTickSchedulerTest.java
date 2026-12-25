package org.dreeam.leaf.lithium;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

// Parity test: bucket queue drain order must equal a vanilla-style
// PriorityQueue (trigger, priority, seq) reference under random load.
public final class LithiumTickSchedulerTest {
    private record Ref(long pos, int type, long trigger, int prio, long seq) {}

    public static void main(String[] a) {
        // Basic order + dedup + budget remainder.
        LithiumTickScheduler s = new LithiumTickScheduler();
        if (!s.offer(1, 7, 100, 0)) throw new AssertionError("offer1");
        if (s.offer(1, 7, 100, 0)) throw new AssertionError("dedup");
        if (!s.hasScheduled(1, 7, 100)) throw new AssertionError("hasScheduled");
        s.offer(2, 7, 100, -3); // higher priority (lower subTickOrder)
        s.offer(3, 7, 99, 5);   // earlier trigger wins over priority
        List<LithiumTickScheduler.Tick> d = s.drainDue(100, 2);
        if (d.size() != 2 || d.get(0).posKey() != 3 || d.get(1).posKey() != 2)
            throw new AssertionError("order/budget " + d);
        d = s.drainDue(100, 10);
        if (d.size() != 1 || d.get(0).posKey() != 1 || !s.isEmpty())
            throw new AssertionError("remainder " + d);
        if (!s.drainDue(1000, 10).isEmpty()) throw new AssertionError("empty drain");

        // Random parity vs PriorityQueue reference, interleaved drains.
        Random r = new Random(42);
        LithiumTickScheduler q = new LithiumTickScheduler();
        PriorityQueue<Ref> ref = new PriorityQueue<>(Comparator
                .comparingLong(Ref::trigger).thenComparingInt(Ref::prio)
                .thenComparingLong(Ref::seq));
        long seq = 0;
        int checks = 0;
        for (int round = 0; round < 200; round++) {
            for (int i = 0; i < 50; i++) {
                long pos = r.nextInt(500), trigger = round + r.nextInt(5);
                int type = r.nextInt(4), prio = r.nextInt(7) - 3;
                boolean added = q.offer(pos, type, trigger, prio);
                boolean refHas = ref.stream().anyMatch(x -> x.pos() == pos
                        && x.type() == type && x.trigger() == trigger);
                if (added == refHas) throw new AssertionError("dedup parity");
                if (added) ref.add(new Ref(pos, type, trigger, prio, seq++));
            }
            int budget = 1 + r.nextInt(80);
            List<LithiumTickScheduler.Tick> got = q.drainDue(round + 2, budget);
            List<Ref> want = new ArrayList<>();
            while (want.size() < budget && !ref.isEmpty()
                    && ref.peek().trigger() <= round + 2) want.add(ref.poll());
            if (got.size() != want.size())
                throw new AssertionError("drain size " + got.size() + " vs " + want.size());
            for (int i = 0; i < got.size(); i++) {
                var g = got.get(i); Ref w = want.get(i);
                if (g.posKey() != w.pos() || g.typeId() != w.type()
                        || g.triggerTick() != w.trigger() || g.priority() != w.prio())
                    throw new AssertionError("order parity round " + round + " i " + i);
                checks++;
            }
            if (q.size() != ref.size()) throw new AssertionError("size parity");
        }
        System.out.println("LithiumTickSchedulerTest OK (parity checks=" + checks + ")");
    }
}
