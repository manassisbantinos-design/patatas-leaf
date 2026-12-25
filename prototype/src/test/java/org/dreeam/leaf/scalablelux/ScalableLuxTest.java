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
        // LightFormatGate: vanilla nibble round-trip + rejection.
        byte[] v = new byte[LightFormatGate.VALUES];
        for (int i = 0; i < v.length; i++) v[i] = (byte) ((i * 7) & 15);
        byte[] payload = LightFormatGate.encode(v);
        eq(LightFormatGate.BYTES, payload.length);
        if (!LightFormatGate.isVanillaFormat(payload)) throw new AssertionError("vanilla");
        if (!java.util.Arrays.equals(v, LightFormatGate.decode(payload))) throw new AssertionError("roundtrip");
        eq(0, LightFormatGate.index(0,0,0)); eq(4095, LightFormatGate.index(15,15,15));
        if (LightFormatGate.isVanillaFormat(new byte[2047])) throw new AssertionError("short");
        if (LightFormatGate.isVanillaFormat(null)) throw new AssertionError("null");
        boolean rejected = false;
        try { byte[] bad = v.clone(); bad[0] = 16; LightFormatGate.encode(bad); }
        catch (IllegalArgumentException e) { rejected = true; }
        if (!rejected) throw new AssertionError("value>15");
        ScalableLuxConfig.setFormatCompatVerified(false);
        if (!ScalableLuxConfig.verifyFormat()) throw new AssertionError("verifyFormat");
        if (!ScalableLuxConfig.effectiveEnabled(true)) throw new AssertionError("gate enables");
        System.out.println("ScalableLuxTest OK");
    }
    static void eq(int e, int g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
