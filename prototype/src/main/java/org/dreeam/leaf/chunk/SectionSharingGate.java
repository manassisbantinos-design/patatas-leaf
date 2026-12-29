// Patatas Leaf prototype — policy gate for chunk-section /
// paletted-container sharing. Audit: LAZY-NBT-PALETTE-AUDIT.md.
// Vanilla already collapses uniform (e.g. all-air) sections to a
// single-value palette with no bit storage, so sharing would only
// save small fixed objects, while sharing a MUTABLE container
// between chunks corrupts both (one block edit edits two chunks,
// then saves to both). This gate has no server caller; it encodes
// the refusal so a future patch cannot share unsafely by accident.
// There is deliberately no DEFAULT_ENABLED config: a flag whose
// on-path is known-unsafe is worse than no flag.
package org.dreeam.leaf.chunk;

/** May two chunk sections share one container object? */
public final class SectionSharingGate {
    public enum PaletteKind { SINGLE_VALUE, INDIRECT, DIRECT, UNKNOWN }
    public enum Decision { SHARE_IMMUTABLE, DO_NOT_SHARE }

    private SectionSharingGate() {}

    /**
     * Share only when the data is provably immutable in practice:
     * single-value palette (uniform section, no bit storage),
     * copy-on-write enforced on EVERY mutation path (setBlock,
     * palette resize, counts, light), and block/fluid/ticking
     * counts NOT shared. Indirect/direct palettes hold real
     * mutable storage; unknown kind fails closed.
     */
    public static Decision decide(PaletteKind kind,
                                  boolean copyOnWriteEnforced,
                                  boolean countsShared) {
        if (kind != PaletteKind.SINGLE_VALUE) return Decision.DO_NOT_SHARE;
        if (!copyOnWriteEnforced) return Decision.DO_NOT_SHARE;
        if (countsShared) return Decision.DO_NOT_SHARE;
        return Decision.SHARE_IMMUTABLE;
    }
}
