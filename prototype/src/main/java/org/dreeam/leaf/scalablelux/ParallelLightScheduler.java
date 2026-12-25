// Patatas Leaf prototype — ScalableLux parallel light scheduling glue.
// NOT wired into Leaf's (Starlight/Moonrise) light engine yet.
// Design: light work is partitioned into worker lanes by chunk
// position. Same chunk always lands on the same lane, so per-chunk
// propagation stays serial exactly like stock; different chunks run
// in parallel. Cross-chunk (neighbour boundary) updates must be
// re-queued to the owning chunk's lane, never applied inline from a
// foreign lane — that is the race ScalableLux-style ports die on.
// Light-data format is untouched (see LightFormatGate).
package org.dreeam.leaf.scalablelux;

public final class ParallelLightScheduler {
    private final int lanes;
    public ParallelLightScheduler(int cores, int configuredWorkers) {
        this.lanes = ScalableLuxConfig.lightWorkers(cores, configuredWorkers);
    }
    public int lanes() { return lanes; }

    /** Stable lane for a chunk; identical input -> identical lane. */
    public int laneFor(int chunkX, int chunkZ) {
        long h = ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        return (int) Math.floorMod(h, lanes);
    }

    /** True if caller may apply an update to (chunkX,chunkZ) inline. */
    public boolean owns(int lane, int chunkX, int chunkZ) {
        return lane == laneFor(chunkX, chunkZ);
    }
}
