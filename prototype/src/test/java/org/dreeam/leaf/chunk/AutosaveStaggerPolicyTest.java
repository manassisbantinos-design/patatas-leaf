package org.dreeam.leaf.chunk;
public final class AutosaveStaggerPolicyTest {
    public static void main(String[] a) {
        if (AutosaveStaggerPolicy.DEFAULT_ENABLED)
            throw new AssertionError("default on");
        int iv = AutosaveStaggerPolicy.DEFAULT_INTERVAL_TICKS;
        // Autosave off: never due, no slot, either mode.
        eq(-1, AutosaveStaggerPolicy.slotFor(42L, 0));
        eq(-1, AutosaveStaggerPolicy.slotFor(42L, -1));
        isFalse(AutosaveStaggerPolicy.isDue(true, 42L, 0L, 0));
        isFalse(AutosaveStaggerPolicy.isDue(false, 42L, 0L, -5));
        eq(-1, AutosaveStaggerPolicy.ticksUntilDue(true, 42L, 0L, 0));
        // Disabled = stock burst: all due at phase 0 only.
        isTrue(AutosaveStaggerPolicy.isDue(false, 42L, 0L, iv));
        isTrue(AutosaveStaggerPolicy.isDue(false, 7L, iv, iv));
        isFalse(AutosaveStaggerPolicy.isDue(false, 42L, 1L, iv));
        eq(0, AutosaveStaggerPolicy.ticksUntilDue(false, 42L, 0L, iv));
        eq(iv - 1, AutosaveStaggerPolicy
            .ticksUntilDue(false, 42L, 1L, iv));
        // Tiny interval falls back to stock even when enabled.
        int tiny = AutosaveStaggerPolicy.MIN_INTERVAL_TICKS - 1;
        isTrue(AutosaveStaggerPolicy.isDue(true, 42L, 0L, tiny));
        isFalse(AutosaveStaggerPolicy.isDue(true, 42L, 1L, tiny));
        // Enabled: due exactly at own slot, once per interval,
        // wait always < one interval (stock worst case).
        long[] keys = {0L, 1L, -1L, 42L, -123456789L,
            Long.MAX_VALUE, Long.MIN_VALUE};
        for (long k : keys) {
            int slot = AutosaveStaggerPolicy.slotFor(k, iv);
            if (slot < 0 || slot >= iv)
                throw new AssertionError("slot range " + slot);
            eq(slot, AutosaveStaggerPolicy.slotFor(k, iv));
            int due = 0;
            for (long t = 0; t < iv; t++) {
                if (AutosaveStaggerPolicy.isDue(true, k, t, iv)) {
                    due++;
                    eq(slot, (int) t);
                }
                int wait = AutosaveStaggerPolicy
                    .ticksUntilDue(true, k, t, iv);
                if (wait < 0 || wait >= iv)
                    throw new AssertionError("wait " + wait);
                if ((wait == 0) != AutosaveStaggerPolicy
                        .isDue(true, k, t, iv))
                    throw new AssertionError("wait/due mismatch");
            }
            eq(1, due);
            // Negative ticks wrap by floorMod, still due at slot.
            isTrue(AutosaveStaggerPolicy
                .isDue(true, k, slot - (long) iv, iv));
        }
        // Spread: 6000 sequential keys hit many distinct slots,
        // no slot takes a burst-sized share.
        boolean[] seen = new boolean[iv];
        int[] perSlot = new int[iv];
        int distinct = 0;
        for (long k = 0; k < iv; k++) {
            int s = AutosaveStaggerPolicy.slotFor(k, iv);
            if (!seen[s]) { seen[s] = true; distinct++; }
            if (++perSlot[s] > 20)
                throw new AssertionError("slot burst " + s);
        }
        if (distinct < iv / 2)
            throw new AssertionError("distinct " + distinct);
        System.out.println("AutosaveStaggerPolicyTest OK");
    }
    static void eq(int e, int g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
    static void isTrue(boolean b) {
        if (!b) throw new AssertionError("expected true");
    }
    static void isFalse(boolean b) {
        if (b) throw new AssertionError("expected false");
    }
}
