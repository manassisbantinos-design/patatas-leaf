package org.dreeam.leaf.noisium;
public final class NoisiumTest {
    public static void main(String[] a) {
        if (NoisiumConfig.effectiveEnabled(true)) throw new AssertionError("parity gate");
        NoisiumConfig.setParityVerified(true);
        if (!NoisiumConfig.effectiveEnabled(true)) throw new AssertionError("enabled");
        if (NoisiumConfig.effectiveEnabled(false)) throw new AssertionError("off");
        SeedParityTest.main(a);
        System.out.println("NoisiumTest OK");
    }
}
