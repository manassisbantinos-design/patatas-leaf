package org.dreeam.leaf.chunk;
public final class ViewDistancePolicyTest {
    public static void main(String[] a) {
        // Clamps: documented server.properties range is 3..32.
        eq(3, ViewDistancePolicy.clampView(2));
        eq(6, ViewDistancePolicy.clampView(6));
        eq(32, ViewDistancePolicy.clampView(99));
        eq(3, ViewDistancePolicy.clampView(Integer.MIN_VALUE));
        // Simulation never exceeds view, never below 3.
        eq(4, ViewDistancePolicy.clampSimulation(4, 6));
        eq(6, ViewDistancePolicy.clampSimulation(10, 6));
        eq(3, ViewDistancePolicy.clampSimulation(2, 6));
        eq(3, ViewDistancePolicy.clampSimulation(5, 2));
        // Exact chunk counts from VIEW-DISTANCE-AUDIT.md table.
        eq(49, ViewDistancePolicy.chunksForRadius(3));
        eq(81, ViewDistancePolicy.chunksForRadius(4));
        eq(121, ViewDistancePolicy.chunksForRadius(5));
        eq(169, ViewDistancePolicy.chunksForRadius(6));
        eq(289, ViewDistancePolicy.chunksForRadius(8));
        // Recommended phone pair is internally consistent.
        eq(ViewDistancePolicy.PHONE_SIMULATION,
           ViewDistancePolicy.clampSimulation(
               ViewDistancePolicy.PHONE_SIMULATION,
               ViewDistancePolicy.PHONE_VIEW));
        System.out.println("ViewDistancePolicyTest OK");
    }
    static void eq(int e, int g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
}
