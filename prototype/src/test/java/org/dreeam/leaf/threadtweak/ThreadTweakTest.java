package org.dreeam.leaf.threadtweak;
public final class ThreadTweakTest {
    public static void main(String[] a) {
        assertEq(7, ThreadTweakConfig.workers(8, 0));
        assertEq(1, ThreadTweakConfig.workers(1, 0));
        assertEq(4, ThreadTweakConfig.workers(8, 4));
        assertEq(8, ThreadTweakConfig.workers(8, 99));
        if (!ThreadTweakConfig.boostMainPriority(8, 8)) throw new AssertionError("boost");
        if (ThreadTweakConfig.boostMainPriority(8, 7)) throw new AssertionError("no boost");
        System.out.println("ThreadTweakTest OK");
    }
    static void assertEq(int e, int g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
