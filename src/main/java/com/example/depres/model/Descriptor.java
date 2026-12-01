package com.example.depres.model;

import java.util.List;
import java.util.Objects;

/**
 * A published descriptor for one coordinate at one version: the dependency declarations
 * it carries plus the original raw bytes those declarations were parsed from / that the
 * lock checksum is computed over.
 *
 * <p>The byte array is defensively copied on construction and on access so callers cannot
 * mutate repository content through the descriptor.
 */
public final class Descriptor {

    private final List<Dependency> dependencies;
    private final byte[] rawBytes;

    public Descriptor(List<Dependency> dependencies, byte[] rawBytes) {
        this.dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        this.rawBytes = Objects.requireNonNull(rawBytes, "rawBytes").clone();
    }

    public static Descriptor empty(byte[] rawBytes) {
        return new Descriptor(List.of(), rawBytes);
    }

    public List<Dependency> dependencies() {
        return dependencies;
    }

    /** Returns a defensive copy of the descriptor's original raw bytes. */
    public byte[] rawBytes() {
        return rawBytes.clone();
    }

    @Override
    public String toString() {
        return "Descriptor{dependencies=" + dependencies + ", bytes=" + rawBytes.length + "}";
    }
}
