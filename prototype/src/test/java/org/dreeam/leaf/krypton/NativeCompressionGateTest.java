package org.dreeam.leaf.krypton;
import org.dreeam.leaf.krypton.NativeCompressionGate.Decision;
import org.dreeam.leaf.krypton.NativeCompressionGate.Libc;
import org.dreeam.leaf.krypton.NativeCompressionGate.March;
public final class NativeCompressionGateTest {
    // Honor 8X / Kirin 710 shape: bionic, API 24 floor, ARMv8.0.
    static Decision decide(boolean on, String arch, Libc rt, Libc so,
                           int devApi, int soApi, March cpu, March soM,
                           boolean selfTest) {
        return NativeCompressionGate.decide(on, arch, rt, so, devApi,
                                            soApi, cpu, soM, selfTest);
    }
    static boolean mayLoad(boolean on, String arch, Libc rt, Libc so,
                           int devApi, int soApi, March cpu, March soM) {
        return NativeCompressionGate.mayAttemptLoad(on, arch, rt, so,
                                                    devApi, soApi,
                                                    cpu, soM);
    }
    public static void main(String[] a) {
        // Default off = stock Leaf, even on a perfect setup.
        if (NativeCompressionGate.DEFAULT_ENABLED) throw new AssertionError("default on");
        eq(Decision.JAVA_FALLBACK, decide(false, "aarch64", Libc.BIONIC,
            Libc.BIONIC, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        if (mayLoad(false, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 24,
                    March.ARMV8_0, March.ARMV8_0))
            throw new AssertionError("load while off");
        // The one good case: enabled, aarch64, bionic .so on
        // bionic, API ok, ARMv8.0 baseline, self-test passed.
        eq(Decision.NATIVE, decide(true, "aarch64", Libc.BIONIC,
            Libc.BIONIC, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        // Desktop glibc: API levels ignored (0/0), v8.2 on v8.2 ok.
        eq(Decision.NATIVE, decide(true, "arm64", Libc.GLIBC,
            Libc.GLIBC, 0, 0, March.ARMV8_2, March.ARMV8_2, true));
        // glibc/musl .so under Android bionic must never be tried.
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", Libc.BIONIC,
            Libc.GLIBC, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", Libc.BIONIC,
            Libc.MUSL, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        // No self-test, wrong arch, unknown/null libc: fallback.
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", Libc.BIONIC,
            Libc.BIONIC, 29, 24, March.ARMV8_0, March.ARMV8_0, false));
        eq(Decision.JAVA_FALLBACK, decide(true, "x86_64", Libc.BIONIC,
            Libc.BIONIC, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        eq(Decision.JAVA_FALLBACK, decide(true, null, Libc.BIONIC,
            Libc.BIONIC, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", Libc.UNKNOWN,
            Libc.UNKNOWN, 29, 24, March.ARMV8_0, March.ARMV8_0, true));
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", null, null,
            29, 24, March.ARMV8_0, March.ARMV8_0, true));
        // Kirin 710 (ARMv8.0) + ARMv8.2/LSE .so: must not even be
        // loaded/self-tested (SIGILL kills the process, no
        // fallback), and a claimed self-test pass cannot
        // override the march mismatch.
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 24,
                    March.ARMV8_0, March.ARMV8_2))
            throw new AssertionError("LSE .so load on Kirin 710");
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", Libc.BIONIC,
            Libc.BIONIC, 29, 24, March.ARMV8_0, March.ARMV8_2, true));
        // Unknown CPU march: ARMv8.0 baseline .so is safe on any
        // aarch64; ARMv8.2 .so is not. Unknown/null .so march:
        // never load (baseline unproven).
        if (!mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 24,
                     March.UNKNOWN, March.ARMV8_0))
            throw new AssertionError("v8.0 baseline on unknown CPU");
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 24,
                    March.UNKNOWN, March.ARMV8_2))
            throw new AssertionError("v8.2 .so on unknown CPU");
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 24,
                    March.ARMV8_2, March.UNKNOWN))
            throw new AssertionError("unknown .so march");
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 24,
                    March.ARMV8_2, null))
            throw new AssertionError("null .so march");
        // Bionic API floor: .so built for API 26 on API 24 device,
        // or unknown API either side: never load.
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 24, 26,
                    March.ARMV8_0, March.ARMV8_0))
            throw new AssertionError("soMinApi above device");
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 0, 24,
                    March.ARMV8_0, March.ARMV8_0))
            throw new AssertionError("unknown device API");
        if (mayLoad(true, "aarch64", Libc.BIONIC, Libc.BIONIC, 29, 0,
                    March.ARMV8_0, March.ARMV8_0))
            throw new AssertionError("unknown .so min API");
        eq(Decision.JAVA_FALLBACK, decide(true, "aarch64", Libc.BIONIC,
            Libc.BIONIC, 24, 26, March.ARMV8_0, March.ARMV8_0, true));
        System.out.println("NativeCompressionGateTest OK");
    }
    static void eq(Decision e, Decision g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
}
