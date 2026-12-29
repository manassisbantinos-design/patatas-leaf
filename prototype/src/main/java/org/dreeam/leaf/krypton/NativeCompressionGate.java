// Patatas Leaf prototype — gate for native (libdeflate) network
// compression. Audit: NATIVE-COMPRESSION-AUDIT.md. Paper/Leaf
// already ship Velocity/crumple natives for Linux glibc/musl
// aarch64; those .so files do NOT load under Android bionic, so
// the phone runs the Java zlib fallback today. This gate is pure
// policy with no server caller yet: it exists so future wiring
// can never try a glibc/musl .so on Android, never boot-fail on
// a missing native, and stays default-off (= stock Leaf).
//
// Two phases, in this order — the ordering is the safety point:
// 1. mayAttemptLoad(...) BEFORE System.load / any self-test.
//    A wrong-libc .so fails load with a catchable
//    UnsatisfiedLinkError, but an ARMv8.2/LSE .so on an ARMv8.0
//    CPU (Kirin 710 / Honor 8X) can dlopen fine and then SIGILL
//    on the first LSE instruction inside the self-test — an
//    uncatchable process kill, not a fallback. March/API must
//    therefore be checked before the .so is ever executed, not
//    inferred from a self-test that already ran it.
// 2. decide(..., selfTestPassed) AFTER a load+round-trip
//    self-test that phase 1 allowed. Re-checks phase 1, so a
//    claimed self-test pass can never override a march/API/
//    libc mismatch.
package org.dreeam.leaf.krypton;

/** Decide native libdeflate vs Java zlib fallback. Never throws. */
public final class NativeCompressionGate {
    public static final String KEY = "performance.krypton.native-compression";
    public static final boolean DEFAULT_ENABLED = false;

    public enum Libc { BIONIC, GLIBC, MUSL, UNKNOWN }
    /** ISA baseline of the CPU / the .so was compiled for. */
    public enum March { ARMV8_0, ARMV8_2, UNKNOWN }
    public enum Decision { NATIVE, JAVA_FALLBACK }

    private NativeCompressionGate() {}

    /**
     * May the caller even load + self-test this .so? Only when
     * ALL hold: explicitly enabled, aarch64, the .so was built
     * for this exact libc (bionic build on Android; a
     * glibc/musl .so under bionic fails to load), on bionic the
     * device API level is known and at/above the .so's minimum
     * API, and the .so's march baseline is known and runnable
     * on this CPU (ARMv8.0 baseline runs on any aarch64;
     * ARMv8.2/LSE requires a CPU known to be ARMv8.2 — Kirin
     * 710 is ARMv8.0, so an LSE build must never be attempted
     * there). Anything else: do not load, Java fallback.
     * API levels are ignored off bionic (pass 0/0 on desktop).
     */
    public static boolean mayAttemptLoad(boolean enabled, String osArch,
                                         Libc runtimeLibc, Libc soLibc,
                                         int deviceApiLevel,
                                         int soMinApiLevel,
                                         March cpuMarch, March soMarch) {
        if (!enabled) return false;
        if (!isAarch64(osArch)) return false;
        if (runtimeLibc == null || runtimeLibc == Libc.UNKNOWN)
            return false;
        if (soLibc != runtimeLibc) return false;
        if (runtimeLibc == Libc.BIONIC
                && (deviceApiLevel <= 0 || soMinApiLevel <= 0
                    || deviceApiLevel < soMinApiLevel))
            return false;
        if (soMarch == null || soMarch == March.UNKNOWN) return false;
        // ARMv8.0 is the aarch64 baseline: safe even if the exact
        // CPU march is unknown. Anything above it needs proof.
        if (soMarch == March.ARMV8_2 && cpuMarch != March.ARMV8_2)
            return false;
        return true;
    }

    /**
     * Use native only when mayAttemptLoad(...) holds AND a
     * load+round-trip self-test already passed on this device.
     * Every other case is the Java fallback, which is always
     * correct, just possibly slower.
     */
    public static Decision decide(boolean enabled, String osArch,
                                  Libc runtimeLibc, Libc soLibc,
                                  int deviceApiLevel, int soMinApiLevel,
                                  March cpuMarch, March soMarch,
                                  boolean selfTestPassed) {
        if (!selfTestPassed) return Decision.JAVA_FALLBACK;
        return mayAttemptLoad(enabled, osArch, runtimeLibc, soLibc,
                              deviceApiLevel, soMinApiLevel,
                              cpuMarch, soMarch)
            ? Decision.NATIVE : Decision.JAVA_FALLBACK;
    }

    static boolean isAarch64(String osArch) {
        return "aarch64".equalsIgnoreCase(osArch)
            || "arm64".equalsIgnoreCase(osArch);
    }
}
