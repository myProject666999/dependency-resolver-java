package com.example.depres.model;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import com.example.depres.util.ByteOrder;

/**
 * A Maven-style coordinate: a group id and an artifact name. The canonical textual form is
 * {@code group:name}; the lock file appends {@code :version}.
 *
 * <p>Instances are immutable and comparable by the unsigned UTF-8 byte order of
 * {@link #key()}, which is the ordering used for lock rows and the resolved listing.
 */
public final class Coordinate implements Comparable<Coordinate> {

    private final String group;
    private final String name;

    public Coordinate(String group, String name) {
        if (group == null || group.isBlank()) {
            throw new IllegalArgumentException("坐标组不能为空");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("坐标名称不能为空");
        }
        if (group.contains(":") || name.contains(":")) {
            throw new IllegalArgumentException("坐标的组与名称不能包含冒号: " + group + ":" + name);
        }
        this.group = group;
        this.name = name;
    }

    public static Coordinate of(String group, String name) {
        return new Coordinate(group, name);
    }

    /** Parses {@code group:name}; used for exclusion tokens and lock coordinate prefixes. */
    public static Coordinate parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("坐标文本为 null");
        }
        int colon = text.indexOf(':');
        if (colon <= 0 || colon == text.length() - 1 || text.indexOf(':', colon + 1) >= 0) {
            throw new IllegalArgumentException("非法坐标文本（应为 组:名称）: " + text);
        }
        return new Coordinate(text.substring(0, colon), text.substring(colon + 1));
    }

    public String group() {
        return group;
    }

    public String name() {
        return name;
    }

    /** Canonical key {@code group:name}. */
    public String key() {
        return group + ":" + name;
    }

    /** Full coordinate with version: {@code group:name:version}. */
    public String withVersion(String version) {
        return key() + ":" + version;
    }

    @Override
    public int compareTo(Coordinate other) {
        int byKey = ByteOrder.compareUtf8Bytes(key(), other.key());
        if (byKey != 0) {
            return byKey;
        }
        // key equality implies group/name equality for well-formed instances.
        return 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Coordinate c)) {
            return false;
        }
        return group.equals(c.group) && name.equals(c.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(group, name);
    }

    @Override
    public String toString() {
        return key();
    }

    /** Convenience for byte-order sorting of coordinate keys. */
    public static int compareByBytes(Coordinate a, Coordinate b) {
        return a.compareTo(b);
    }

    byte[] keyUtf8() {
        return key().getBytes(StandardCharsets.UTF_8);
    }
}
