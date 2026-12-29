package org.dreeam.leaf.chunk;
import org.dreeam.leaf.chunk.SectionSharingGate.Decision;
import org.dreeam.leaf.chunk.SectionSharingGate.PaletteKind;
public final class SectionSharingGateTest {
    public static void main(String[] a) {
        // Only uniform + COW + unshared counts may share.
        eq(Decision.SHARE_IMMUTABLE,
           SectionSharingGate.decide(PaletteKind.SINGLE_VALUE, true, false));
        // Mutable storage never shares, even with COW claimed.
        eq(Decision.DO_NOT_SHARE,
           SectionSharingGate.decide(PaletteKind.INDIRECT, true, false));
        eq(Decision.DO_NOT_SHARE,
           SectionSharingGate.decide(PaletteKind.DIRECT, true, false));
        // Unknown kind / null fail closed.
        eq(Decision.DO_NOT_SHARE,
           SectionSharingGate.decide(PaletteKind.UNKNOWN, true, false));
        eq(Decision.DO_NOT_SHARE,
           SectionSharingGate.decide(null, true, false));
        // No COW, or shared counts: corruption paths, refused.
        eq(Decision.DO_NOT_SHARE,
           SectionSharingGate.decide(PaletteKind.SINGLE_VALUE, false, false));
        eq(Decision.DO_NOT_SHARE,
           SectionSharingGate.decide(PaletteKind.SINGLE_VALUE, true, true));
        System.out.println("SectionSharingGateTest OK");
    }
    static void eq(Decision e, Decision g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
}
