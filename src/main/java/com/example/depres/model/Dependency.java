package com.example.depres.model;

import java.util.List;
import java.util.Objects;

/**
 * One dependency declaration inside a descriptor (or one of the root's direct
 * dependencies): a target {@link Coordinate}, a raw version-requirement string (parsed
 * lazily by the resolver so range errors can carry the traversal path), and an optional
 * immutable list of path-scoped {@link Exclusion} patterns.
 *
 * <p>The raw requirement is retained rather than a parsed {@link Requirement} because the
 * same declaration text is parsed in the context of the request path when the resolver
 * encounters it; this also lets a fake repository build descriptors from plain strings.
 */
public final class Dependency {

    private final Coordinate coordinate;
    private final String requirementRaw;
    private final List<Exclusion> exclusions;

    public Dependency(Coordinate coordinate, String requirementRaw, List<Exclusion> exclusions) {
        this.coordinate = Objects.requireNonNull(coordinate, "coordinate");
        if (requirementRaw == null || requirementRaw.isBlank()) {
            throw new IllegalArgumentException("依赖的版本要求不能为空: " + coordinate);
        }
        this.requirementRaw = requirementRaw;
        this.exclusions = exclusions == null ? List.of() : List.copyOf(exclusions);
    }

    public static Dependency of(String group, String name, String requirement) {
        return new Dependency(Coordinate.of(group, name), requirement, List.of());
    }

    public static Dependency of(String group, String name, String requirement, Exclusion... exclusions) {
        return new Dependency(Coordinate.of(group, name), requirement, List.of(exclusions));
    }

    public static Dependency of(Coordinate coordinate, String requirement, List<Exclusion> exclusions) {
        return new Dependency(coordinate, requirement, exclusions);
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public String requirementRaw() {
        return requirementRaw;
    }

    public List<Exclusion> exclusions() {
        return exclusions;
    }

    /** Parses the requirement without path context. */
    public Requirement requirement() {
        return Requirement.parse(requirementRaw);
    }

    /** Parses the requirement, attaching the declaring request path to errors. */
    public Requirement requirement(String path) {
        return Requirement.parse(requirementRaw, path);
    }

    @Override
    public String toString() {
        String excl = exclusions.isEmpty() ? "" : " exclusions=" + exclusions;
        return coordinate.key() + ":" + requirementRaw + excl;
    }
}
