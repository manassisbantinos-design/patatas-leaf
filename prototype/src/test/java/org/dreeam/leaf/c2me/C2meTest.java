package org.dreeam.leaf.c2me;
public final class C2meTest {
    public static void main(String[] a) {
        if (C2meConfig.effectiveEnabled(true)) throw new AssertionError("gates");
        C2meConfig.setBenchmarkProven(true);
        C2meConfig.setSeedParityVerified(true);
        if (C2meConfig.effectiveEnabled(true)) throw new AssertionError("soak gate");
        C2meConfig.setCorruptionSoakPassed(true);
        if (!C2meConfig.effectiveEnabled(true)) throw new AssertionError("enabled");
        if (C2meConfig.effectiveEnabled(false)) throw new AssertionError("off");
        eq(6, C2meConfig.genWorkers(8, 0));
        eq(1, C2meConfig.genWorkers(1, 0));
        eq(3, C2meConfig.genWorkers(8, 3));
        eq(8, C2meConfig.genWorkers(8, 99));
        if (!C2meConfig.stageEnabled(C2meConfig.Stage.WORLDGEN, true, false))
            throw new AssertionError("worldgen stage");
        if (C2meConfig.stageEnabled(C2meConfig.Stage.LIGHTING, true, false))
            throw new AssertionError("lighting needs ScalableLux");
        if (!C2meConfig.stageEnabled(C2meConfig.Stage.LIGHTING, true, true))
            throw new AssertionError("lighting stage");
        System.out.println("C2meTest OK");
    }
    static void eq(int e, int g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
