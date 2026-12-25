package org.dreeam.leaf.c2me;

import java.util.Arrays;

public final class C2meDeltaTest {
    // Deterministic pseudo-worldgen: same seed+section = same value.
    static long section(long seed, int i) {
        long x = seed ^ (i * 0x9E3779B97F4A7C15L);
        for (int r = 0; r < 64; r++) x = (x ^ (x >>> 29)) * 0xBF58476D1CE4E5B9L;
        return x;
    }

    public static void main(String[] a) {
        long seed = 123456789L;
        int sections = 24; // chunk column sections
        long[] serial = C2meDeltaScheduler.runSections(sections, 1, i -> section(seed, i));
        for (int workers : new int[]{2, 4, 6, 8, 99}) {
            long[] par = C2meDeltaScheduler.runSections(sections, workers,
                    i -> section(seed, i));
            if (!Arrays.equals(serial, par))
                throw new AssertionError("parity workers=" + workers);
            if (C2meDeltaScheduler.parityHash(serial)
                    != C2meDeltaScheduler.parityHash(par))
                throw new AssertionError("hash workers=" + workers);
        }
        // Different seed must differ (hash actually sensitive).
        long[] other = C2meDeltaScheduler.runSections(sections, 4, i -> section(seed + 1, i));
        if (C2meDeltaScheduler.parityHash(serial)
                == C2meDeltaScheduler.parityHash(other))
            throw new AssertionError("seed insensitive");
        // Empty + single section.
        if (C2meDeltaScheduler.runSections(0, 4, i -> 1L).length != 0)
            throw new AssertionError("empty");
        if (C2meDeltaScheduler.runSections(1, 4, i -> section(seed, i))[0] != serial[0])
            throw new AssertionError("single");
        // Failure aborts whole chunk, no partial result.
        boolean aborted = false;
        try {
            C2meDeltaScheduler.runSections(sections, 4, i -> {
                if (i == 7) throw new RuntimeException("boom");
                return section(seed, i);
            });
        } catch (IllegalStateException e) {
            aborted = true;
        }
        if (!aborted) throw new AssertionError("failure must abort");
        System.out.println("C2meDeltaTest OK");
    }
}
