// Patatas Leaf prototype — view/simulation distance policy.
// Audit: VIEW-DISTANCE-AUDIT.md. Since 1.18 there is no separate
// no-tick-view-distance setting: view-distance = chunks sent /
// visible (not ticked), simulation-distance = chunks ticked,
// both in server.properties, documented range 3..32. This is
// pure arithmetic/clamps with no server caller; the app owns
// the actual defaults (currently view 6 / simulation 3, with
// 6/4 recommended to A/B on the phone).
package org.dreeam.leaf.chunk;

/** Clamp and size view/simulation distances. Never throws. */
public final class ViewDistancePolicy {
    public static final int MIN = 3;
    public static final int MAX = 32;
    /** Recommended phone default pair to A/B (not proven). */
    public static final int PHONE_VIEW = 6;
    public static final int PHONE_SIMULATION = 4;

    private ViewDistancePolicy() {}

    public static int clampView(int view) {
        return Math.max(MIN, Math.min(MAX, view));
    }

    /** Simulation above view only costs CPU; clamp into 3..view. */
    public static int clampSimulation(int simulation, int view) {
        int v = clampView(view);
        return Math.max(MIN, Math.min(v, simulation));
    }

    /** Chunks in a (2r+1)^2 square for radius r (clamped). */
    public static int chunksForRadius(int radius) {
        int side = 2 * clampView(radius) + 1;
        return side * side;
    }
}
