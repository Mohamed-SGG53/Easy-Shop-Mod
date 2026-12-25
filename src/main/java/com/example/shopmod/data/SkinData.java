package com.example.shopmod.data;

import java.util.zip.CRC32;

/** Limits and checks shared by the client and the server for skin PNG transfer. */
public final class SkinData {

    /** A client-to-server custom payload is limited to 32767 bytes, including its header. */
    public static final int MAX_BYTES = 32000;
    /** Most skins a client reports as already cached (24 bytes each on the wire). */
    public static final int MAX_KNOWN = 1000;

    private SkinData() {}

    public static long hash(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data);
        return ((long) data.length << 32) | crc.getValue();
    }

    /** True for a small PNG of at most 128x128. Only reads the header, never decodes the image. */
    public static boolean isValid(byte[] d) {
        if (d == null || d.length < 24 || d.length > MAX_BYTES) return false;
        if ((d[0] & 0xFF) != 0x89 || d[1] != 'P' || d[2] != 'N' || d[3] != 'G') return false;
        int w = readInt(d, 16), h = readInt(d, 20);
        return w >= 8 && h >= 8 && w <= 128 && h <= 128;
    }

    private static int readInt(byte[] d, int o) {
        return ((d[o] & 0xFF) << 24) | ((d[o + 1] & 0xFF) << 16) | ((d[o + 2] & 0xFF) << 8) | (d[o + 3] & 0xFF);
    }
}
