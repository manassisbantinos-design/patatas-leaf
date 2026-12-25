// Patatas Leaf prototype — Noisium seed-parity harness (not wired into
// worldgen). Models the two Noisium changes that can alter terrain:
//   1. biome fill loop reorder (x,y,z) -> (y,z,x)
//   2. direct paletted-storage writes + manual section counts instead
//      of setBlockState() recounting
// Parity holds ONLY if the noise sampler is a pure function of
// (seed, x, y, z). A stateful/sequential RNG sampler changes values
// when loop order changes — verify() must catch that (negative
// control in SeedParityTest), which is the whole point of the gate:
// NoisiumConfig.setParityVerified(true) only after this passes
// against the real Leaf noise sampler for fixed seeds.
package org.dreeam.leaf.noisium;

import java.util.Arrays;

public final class SeedParity {
    private SeedParity() {}

    /** Pure positional noise: same (seed,x,y,z) -> same value, any order. */
    @FunctionalInterface
    public interface NoiseSampler {
        double sample(long seed, int x, int y, int z);
    }

    /** Deterministic value-noise stand-in for the vanilla density sampler. */
    public static NoiseSampler valueNoise() {
        return (seed, x, y, z) -> {
            double n = hash01(seed, x >> 2, y >> 2, z >> 2) * 2.0 - 1.0;
            double f = hash01(seed ^ 0x9E3779B97F4A7C15L, x, y, z) * 0.25 - 0.125;
            return n + f;
        };
    }

    private static double hash01(long seed, int x, int y, int z) {
        long h = seed;
        h ^= (long) x * 0xBF58476D1CE4E5B9L;
        h ^= (long) y * 0x94D049BB133111EBL;
        h ^= (long) z * 0x2545F4914F6CDD1DL;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L; // splitmix64 finalizer
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }

    public record ChunkResult(int[] blocks, int[] biomes,
                              int nonEmpty, int ticking, int fluid,
                              long hash) {}

    public record Result(long checks, long mismatches, long combinedHash) {
        public boolean passed() { return mismatches == 0 && checks > 0; }
    }

    private static int blockId(double density, int y) {
        if (density <= 0.0) return y < 0 ? 3 : 0;        // fluid / air
        if (density < 0.08) return 2;                     // surface
        return 1;                                         // stone
    }

    private static boolean isFluid(int id) { return id == 3; }
    private static boolean isTicking(int id) { return id == 2; }

    private static long fnv(long h, int v) {
        h ^= v & 0xFFFFFFFFL;
        return h * 0x100000001B3L;
    }

    /** Vanilla order: x outer, then y, then z; counts via recount. */
    public static ChunkResult vanillaFill(NoiseSampler s, long seed,
                                          int chunkX, int chunkZ,
                                          int minY, int height) {
        int[] blocks = new int[16 * height * 16];
        int[] biomes = new int[4 * (height / 4) * 4];
        for (int x = 0; x < 16; x++)
            for (int yi = 0; yi < height; yi++)
                for (int z = 0; z < 16; z++) {
                    int y = minY + yi;
                    double d = s.sample(seed, chunkX * 16 + x, y, chunkZ * 16 + z)
                            - (y - 64) * 0.01;
                    blocks[(yi * 16 + z) * 16 + x] = blockId(d, y);
                }
        for (int x = 0; x < 4; x++)
            for (int y = 0; y < height / 4; y++)
                for (int z = 0; z < 4; z++)
                    biomes[(y * 4 + z) * 4 + x] = biomeId(s, seed,
                            chunkX * 4 + x, minY / 4 + y, chunkZ * 4 + z);
        int nonEmpty = 0, ticking = 0, fluid = 0;
        for (int id : blocks) {
            if (id != 0) nonEmpty++;
            if (isTicking(id)) ticking++;
            if (isFluid(id)) fluid++;
        }
        return finish(blocks, biomes, nonEmpty, ticking, fluid);
    }

    /** Noisium order: y outer, then z, then x; direct index; manual counts. */
    public static ChunkResult optimisedFill(NoiseSampler s, long seed,
                                            int chunkX, int chunkZ,
                                            int minY, int height) {
        int[] blocks = new int[16 * height * 16];
        int[] biomes = new int[4 * (height / 4) * 4];
        int nonEmpty = 0, ticking = 0, fluid = 0;
        for (int yi = 0; yi < height; yi++) {
            int y = minY + yi;
            double gradient = (y - 64) * 0.01; // cached per row (cell-dim style)
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++) {
                    double d = s.sample(seed, chunkX * 16 + x, y, chunkZ * 16 + z)
                            - gradient;
                    int id = blockId(d, y);
                    blocks[(yi * 16 + z) * 16 + x] = id; // direct storage write
                    if (id != 0) nonEmpty++;
                    if (isTicking(id)) ticking++;
                    if (isFluid(id)) fluid++;
                }
        }
        for (int y = 0; y < height / 4; y++)
            for (int z = 0; z < 4; z++)
                for (int x = 0; x < 4; x++)
                    biomes[(y * 4 + z) * 4 + x] = biomeId(s, seed,
                            chunkX * 4 + x, minY / 4 + y, chunkZ * 4 + z);
        return finish(blocks, biomes, nonEmpty, ticking, fluid);
    }

    private static int biomeId(NoiseSampler s, long seed, int x, int y, int z) {
        double t = s.sample(seed ^ 0x51ED270B5A1C0FF5L, x, y, z);
        return t < -0.4 ? 0 : t < 0.2 ? 1 : t < 0.7 ? 2 : 3;
    }

    private static ChunkResult finish(int[] blocks, int[] biomes,
                                      int nonEmpty, int ticking, int fluid) {
        long h = 0xCBF29CE484222325L;
        for (int id : blocks) h = fnv(h, id);
        for (int id : biomes) h = fnv(h, id + 101);
        h = fnv(h, nonEmpty); h = fnv(h, ticking); h = fnv(h, fluid);
        return new ChunkResult(blocks, biomes, nonEmpty, ticking, fluid, h);
    }

    public static boolean sameChunk(ChunkResult a, ChunkResult b) {
        return a.hash() == b.hash()
                && a.nonEmpty() == b.nonEmpty()
                && a.ticking() == b.ticking()
                && a.fluid() == b.fluid()
                && Arrays.equals(a.blocks(), b.blocks())
                && Arrays.equals(a.biomes(), b.biomes());
    }

    /** Compare vanilla vs optimised over seeds x chunk coords (incl. negatives). */
    public static Result verify(NoiseSampler s, long[] seeds,
                                int[][] chunks, int minY, int height) {
        long checks = 0, mismatches = 0, combined = 0xCBF29CE484222325L;
        for (long seed : seeds)
            for (int[] c : chunks) {
                ChunkResult v = vanillaFill(s, seed, c[0], c[1], minY, height);
                ChunkResult o = optimisedFill(s, seed, c[0], c[1], minY, height);
                checks++;
                if (!sameChunk(v, o)) mismatches++;
                combined = fnv(combined, (int) (v.hash() ^ (v.hash() >>> 32)));
            }
        return new Result(checks, mismatches, combined);
    }
}
