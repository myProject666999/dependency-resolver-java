package com.example.depres.lock;

import java.util.Objects;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;

/**
 * One lock row: {@code group:name:version sha256=<lowercase hex of descriptor bytes>}.
 */
public final class LockEntry {

    private final Coordinate coordinate;
    private final String versionRaw;
    private final Version version;
    private final String sha256;

    public LockEntry(Coordinate coordinate, String versionRaw, String sha256) {
        this.coordinate = Objects.requireNonNull(coordinate, "coordinate");
        if (versionRaw == null || versionRaw.isBlank()) {
            throw new IllegalArgumentException("锁条目版本为空: " + coordinate);
        }
        this.versionRaw = versionRaw;
        this.version = Version.parse(versionRaw);
        if (sha256 == null || !sha256.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("锁条目摘要必须是 64 位十六进制: " + sha256);
        }
        this.sha256 = sha256.toLowerCase(java.util.Locale.ROOT);
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    /** The version string as written in the lock row. */
    public String versionRaw() {
        return versionRaw;
    }

    /** Parsed version (for interval checks). */
    public Version version() {
        return version;
    }

    /** Lowercase SHA-256 hex of the descriptor raw bytes. */
    public String sha256() {
        return sha256;
    }

    /** The exact row text without line terminator. */
    public String line() {
        return coordinate.key() + ":" + versionRaw + " sha256=" + sha256;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof LockEntry other)) {
            return false;
        }
        return coordinate.equals(other.coordinate) && versionRaw.equals(other.versionRaw)
                && sha256.equals(other.sha256);
    }

    @Override
    public int hashCode() {
        return Objects.hash(coordinate, versionRaw, sha256);
    }

    @Override
    public String toString() {
        return line();
    }
}
