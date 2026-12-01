package com.example.depres.util;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;

/**
 * Byte-order helpers: the lock rows and the result listing are ordered by the UTF-8 bytes
 * of the coordinate key ({@code group:name}), compared as unsigned bytes. This is the
 * "坐标字节序" required by the specification and is independent of the JVM's default
 * string ordering for non-ASCII names.
 */
public final class ByteOrder {

    private ByteOrder() {
    }

    public static int compareUtf8Bytes(String a, String b) {
        byte[] x = a.getBytes(StandardCharsets.UTF_8);
        byte[] y = b.getBytes(StandardCharsets.UTF_8);
        int n = Math.min(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int bx = x[i] & 0xFF;
            int by = y[i] & 0xFF;
            if (bx != by) {
                return bx - by;
            }
        }
        return x.length - y.length;
    }

    public static Comparator<String> utf8ByteOrder() {
        return ByteOrder::compareUtf8Bytes;
    }
}
