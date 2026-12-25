package org.dreeam.leaf.scalablelux;
public final class ScalableLuxTest {
    public static void main(String[] a) {
        if (ScalableLuxConfig.effectiveEnabled(true)) throw new AssertionError("format gate");
        ScalableLuxConfig.setFormatCompatVerified(true);
        if (!ScalableLuxConfig.effectiveEnabled(true)) throw new AssertionError("enabled");
        if (ScalableLuxConfig.effectiveEnabled(false)) throw new AssertionError("off");
        eq(6, ScalableLuxConfig.lightWorkers(8, 0));
        eq(1, ScalableLuxConfig.lightWorkers(1, 0));
        eq(2, ScalableLuxConfig.lightWorkers(8, 2));
        eq(8, ScalableLuxConfig.lightWorkers(8, 99));
        System.out.println("ScalableLuxTest OK");
    }
    static void eq(int e, int g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
