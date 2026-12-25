package org.dreeam.leaf.noisium;

import java.util.concurrent.atomic.AtomicLong;

public final class SeedParityTest {
    public static void main(String[] a) {
        long[] seeds = {0L, 1L, -1L, 42L, Long.MIN_VALUE, Long.MAX_VALUE,
                0x123456789ABCDEFL, -987654321L};
        int[][] chunks = {{0, 0}, {1, 0}, {0, -1}, {-1, -1}, {-17, 23},
                {1000, -1000}, {-1875000, 1875000}}; // incl. world-border-ish

        // Pure positional sampler: loop reorder must be bit-identical.
        SeedParity.Result r = SeedParity.verify(
                SeedParity.valueNoise(), seeds, chunks, -64, 384);
        if (!r.passed())
            throw new AssertionError("parity failed: " + r.mismatches()
                    + "/" + r.checks() + " chunks differ");
        // Determinism: same input -> same combined hash on re-run.
        SeedParity.Result r2 = SeedParity.verify(
                SeedParity.valueNoise(), seeds, chunks, -64, 384);
        if (r.combinedHash() != r2.combinedHash())
            throw new AssertionError("non-deterministic hash");
        // Different seed must (overwhelmingly) change terrain hash.
        SeedParity.Result other = SeedParity.verify(
                SeedParity.valueNoise(), new long[]{43L}, chunks, -64, 384);
        SeedParity.Result base = SeedParity.verify(
                SeedParity.valueNoise(), new long[]{42L}, chunks, -64, 384);
        if (other.combinedHash() == base.combinedHash())
            throw new AssertionError("seed-insensitive hash");

        // Negative control: stateful sequential RNG (order-dependent)
        // MUST be caught — this is what the gate exists for.
        AtomicLong state = new AtomicLong(12345L);
        SeedParity.NoiseSampler stateful = (seed, x, y, z) -> {
            long v = state.updateAndGet(s -> s * 6364136223846793005L + 1442695040888963407L);
            return ((v >>> 11) * 0x1.0p-53) * 2.0 - 1.0;
        };
        SeedParity.Result bad = SeedParity.verify(stateful,
                new long[]{42L}, new int[][]{{0, 0}}, -64, 384);
        if (bad.passed())
            throw new AssertionError("gate missed order-dependent sampler");

        System.out.println("SeedParityTest OK (" + r.checks()
                + " chunks, hash=" + Long.toHexString(r.combinedHash()) + ")");
    }
}
