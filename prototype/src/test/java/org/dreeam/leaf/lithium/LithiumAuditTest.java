package org.dreeam.leaf.lithium;
public final class LithiumAuditTest {
    public static void main(String[] a) {
        // Already-present modules: recognised, never re-portable.
        if (!LithiumAuditConfig.isPresent("entity.equipment_tracking"))
            throw new AssertionError("present equipment_tracking");
        if (!LithiumAuditConfig.isPresent("world.block_entity_ticking.sleeping"))
            throw new AssertionError("present sleeping BE");
        if (LithiumAuditConfig.isPresent("entity.collisions"))
            throw new AssertionError("candidate not present");
        if (LithiumAuditConfig.isPresent(null)) throw new AssertionError("null");
        // Gates closed: nothing allowed.
        if (LithiumAuditConfig.portAllowed("entity.collisions", true))
            throw new AssertionError("gates closed");
        LithiumAuditConfig.setBenchmarkProven(true);
        if (LithiumAuditConfig.portAllowed("entity.collisions", true))
            throw new AssertionError("parity gate");
        LithiumAuditConfig.setParityVerified(true);
        if (!LithiumAuditConfig.portAllowed("entity.collisions", true))
            throw new AssertionError("candidate allowed");
        // Double-port guard + unknown module + configured off.
        if (LithiumAuditConfig.portAllowed("chunk.palette", true))
            throw new AssertionError("double-port guard");
        if (LithiumAuditConfig.portAllowed("no.such.module", true))
            throw new AssertionError("unknown module");
        if (LithiumAuditConfig.portAllowed("ai.pathing", false))
            throw new AssertionError("configured off");
        if (LithiumAuditConfig.portAllowed(null, true))
            throw new AssertionError("null module");
        // Present/candidate sets must stay disjoint.
        for (String m : LithiumAuditConfig.CANDIDATES)
            if (LithiumAuditConfig.PRESENT.contains(m))
                throw new AssertionError("overlap " + m);
        System.out.println("LithiumAuditTest OK (present="
                + LithiumAuditConfig.PRESENT.size() + " candidates="
                + LithiumAuditConfig.CANDIDATES.size() + ")");
    }
}
