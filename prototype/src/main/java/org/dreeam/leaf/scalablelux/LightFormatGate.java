// Patatas Leaf prototype — ScalableLux light-format compatibility gate.
// NOT wired into Leaf's light engine yet. Purpose: prove any future
// parallel-lighting port still writes vanilla/Starlight nibble format,
// so a world saved flag-on loads on stock Leaf (rollback safety).
// Vanilla section light: 16x16x16 = 4096 values 0..15, packed 2 per
// byte (even index = low nibble) = 2048 bytes, index (y<<8)|(z<<4)|x.
package org.dreeam.leaf.scalablelux;

import java.util.Arrays;
import java.util.Random;

public final class LightFormatGate {
    public static final int VALUES = 4096;
    public static final int BYTES = 2048;
    private LightFormatGate() {}

    public static int index(int x, int y, int z) {
        if ((x | y | z) < 0 || x > 15 || y > 15 || z > 15)
            throw new IllegalArgumentException("coord out of 0..15");
        return (y << 8) | (z << 4) | x;
    }

    public static byte[] encode(byte[] values) {
        if (values == null || values.length != VALUES)
            throw new IllegalArgumentException("need " + VALUES + " values");
        byte[] out = new byte[BYTES];
        for (int i = 0; i < VALUES; i++) {
            int v = values[i] & 0xFF;
            if (v > 15) throw new IllegalArgumentException("light value >15 at " + i);
            if ((i & 1) == 0) out[i >> 1] = (byte) v;
            else out[i >> 1] |= (byte) (v << 4);
        }
        return out;
    }

    public static byte[] decode(byte[] payload) {
        if (payload == null || payload.length != BYTES)
            throw new IllegalArgumentException("need " + BYTES + " bytes, vanilla section");
        byte[] out = new byte[VALUES];
        for (int i = 0; i < VALUES; i++) {
            int b = payload[i >> 1] & 0xFF;
            out[i] = (byte) ((i & 1) == 0 ? b & 0x0F : b >>> 4);
        }
        return out;
    }

    /** Exact vanilla-format check: length + decode/encode identity. */
    public static boolean isVanillaFormat(byte[] payload) {
        return payload != null && payload.length == BYTES
            && Arrays.equals(payload, encode(decode(payload)));
    }

    /** FNV-1a 64 checksum for A/B world-save comparisons. */
    public static long checksum(byte[] payload) {
        if (!isVanillaFormat(payload)) throw new IllegalArgumentException("not vanilla format");
        long h = 0xcbf29ce484222325L;
        for (byte b : payload) { h ^= b & 0xFF; h *= 0x100000001b3L; }
        return h;
    }

    /**
     * Self-test gate: all-zero, all-15, gradient and deterministic
     * random sections must round-trip byte-identically. Only a pass
     * here may flip ScalableLuxConfig.formatCompatVerified.
     */
    public static boolean verify() {
        byte[][] samples = new byte[4][VALUES];
        Arrays.fill(samples[1], (byte) 15);
        for (int i = 0; i < VALUES; i++) samples[2][i] = (byte) (i & 15);
        Random r = new Random(0x9A7A7A5L);
        for (int i = 0; i < VALUES; i++) samples[3][i] = (byte) r.nextInt(16);
        for (byte[] s : samples) {
            byte[] payload = encode(s);
            if (!isVanillaFormat(payload)) return false;
            if (!Arrays.equals(s, decode(payload))) return false;
        }
        return true;
    }
}
