package org.dreeam.leaf.chunk;

public final class ChunkPolicyCallerTest {
    public static void main(String[] args) {
        // Both inactive = stock ceiling + state reset, even hot
        // and overloaded; re-enable starts clean.
        ChunkPolicyCaller c = new ChunkPolicyCaller();
        eq(4, c.onSample(false, false, 3, 4, 6, 99.0, 500, 20));
        eq(0, c.thermalLevel());
        eq(0, c.consecutiveOver());

        // Governor: 3 consecutive over samples step 4 -> 3,
        // counters/cooldown reset on the change.
        c = new ChunkPolicyCaller();
        eq(4, c.onSample(true, false, 4, 4, 6, 50.0, 300, 20));
        eq(4, c.onSample(true, false, 4, 4, 6, 50.0, 300, 20));
        eq(3, c.onSample(true, false, 4, 4, 6, 50.0, 300, 20));
        eq(0, c.consecutiveOver());
        eq(0, c.ticksSinceLastChange());
        // Cooldown blocks restore; after 60 s + 10 under samples
        // it steps back up exactly one.
        int sim = 3;
        for (int i = 0; i < 59; i++)
            sim = c.onSample(true, false, sim, 4, 6, 20.0, 300, 20);
        eq(3, sim);
        for (int i = 0; i < 12 && sim == 3; i++)
            sim = c.onSample(true, false, sim, 4, 6, 20.0, 300, 20);
        eq(4, sim);

        // Hysteresis band and invalid MSPT reset evidence.
        c = new ChunkPolicyCaller();
        c.onSample(true, false, 4, 4, 6, 50.0, 300, 20);
        c.onSample(true, false, 4, 4, 6, 50.0, 300, 20);
        eq(4, c.onSample(true, false, 4, 4, 6, 40.0, 300, 20));
        eq(0, c.consecutiveOver());
        c.onSample(true, false, 4, 4, 6, 50.0, 300, 20);
        c.onSample(true, false, 4, 4, 6, 50.0, 300, 20);
        eq(4, c.onSample(true, false, 4, 4, 6, Double.NaN, 300, 20));
        eq(0, c.consecutiveOver());

        // Thermal only: 42 C caps 5 -> 4, 45 C -> floor 3,
        // bad sensor holds, cooling restores stepwise, turning
        // thermal off restores stock at once.
        c = new ChunkPolicyCaller();
        eq(5, c.onSample(false, true, 5, 5, 6, 20.0, 390, 20));
        eq(4, c.onSample(false, true, 5, 5, 6, 20.0, 420, 20));
        eq(3, c.onSample(false, true, 4, 5, 6, 20.0, 450, 20));
        eq(3, c.onSample(false, true, 3, 5, 6, 20.0,
                         Integer.MIN_VALUE, 20));
        eq(4, c.onSample(false, true, 3, 5, 6, 20.0, 410, 20));
        eq(5, c.onSample(false, false, 4, 5, 6, 20.0, 410, 20));
        eq(0, c.thermalLevel());

        // Thermal-only restore is stepwise even when the cap
        // gap is wide: cool from floor, configured 6 -> 4 not
        // 6; L2 cooling to L1, configured 8 -> 4 not 7.
        c = new ChunkPolicyCaller();
        eq(4, c.onSample(false, true, 3, 6, 6, 20.0, 390, 20));
        c = new ChunkPolicyCaller();
        eq(3, c.onSample(false, true, 8, 8, 10, 20.0, 460, 20));
        eq(4, c.onSample(false, true, 3, 8, 10, 20.0, 410, 20));

        // Combined: thermal cap wins over a healthy governor;
        // user lowering configured applies immediately.
        c = new ChunkPolicyCaller();
        eq(3, c.onSample(true, true, 5, 5, 6, 20.0, 460, 20));
        eq(3, c.onSample(true, true, 3, 3, 6, 20.0, 300, 20));
        // Never above ceiling/view, never below floor.
        eq(4, new ChunkPolicyCaller()
            .onSample(true, true, 32, 32, 4, 20.0, 300, 20));
        eq(3, new ChunkPolicyCaller()
            .onSample(true, true, 3, 3, 6, 99.0, 900, 20));

        // Delegations keep stock semantics when inactive.
        eq(169, ChunkPolicyCaller.chunkSendAllowed(
            false, 0, 169, 99.0));
        eq(4, ChunkPolicyCaller.chunkSendAllowed(
            true, 0, 169, 20.0));
        int iv = AutosaveStaggerPolicy.DEFAULT_INTERVAL_TICKS;
        isTrue(ChunkPolicyCaller.autosaveDue(false, 42L, 0L, iv));
        isFalse(ChunkPolicyCaller.autosaveDue(false, 42L, 1L, iv));
        System.out.println("ChunkPolicyCallerTest OK");
    }

    private static void eq(int want, int got) {
        if (want != got)
            throw new AssertionError("want " + want + " got " + got);
    }
    private static void isTrue(boolean b) {
        if (!b) throw new AssertionError("want true");
    }
    private static void isFalse(boolean b) {
        if (b) throw new AssertionError("want false");
    }
}
