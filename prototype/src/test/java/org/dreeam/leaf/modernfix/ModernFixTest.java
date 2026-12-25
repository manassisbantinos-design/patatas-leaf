package org.dreeam.leaf.modernfix;
public final class ModernFixTest {
    public static void main(String[] a) {
        if (ModernFixConfig.deferStartupTask(false, true, 700)) throw new AssertionError("off defer");
        if (!ModernFixConfig.deferStartupTask(true, true, 700)) throw new AssertionError("defer phone");
        if (ModernFixConfig.deferStartupTask(true, false, 700)) throw new AssertionError("critical no defer");
        if (ModernFixConfig.deferStartupTask(true, true, 4096)) throw new AssertionError("big heap no defer");
        if (!ModernFixConfig.shouldTrim(true, 70, 700)) throw new AssertionError("trim low");
        if (ModernFixConfig.shouldTrim(true, 350, 700)) throw new AssertionError("no trim ok");
        if (ModernFixConfig.shouldTrim(false, 0, 700)) throw new AssertionError("off no trim");
        assertEq(35, ModernFixConfig.reloadCacheCapMb(700));
        assertEq(8, ModernFixConfig.reloadCacheCapMb(64));
        assertEq(128, ModernFixConfig.reloadCacheCapMb(8192));
        System.out.println("ModernFixTest OK");
    }
    static void assertEq(long e, long g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
