package com.example.depres.resolve;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import com.example.depres.model.Coordinate;
import com.example.depres.util.ByteOrder;

/**
 * The deterministic outcome of a resolution: the retained resolved nodes in coordinate
 * byte order, plus any warnings collected under {@link ConflictPolicy#WARN}.
 *
 * <p>{@link #toCanonicalString()} is the stable textual form required by the spec: one
 * line per coordinate in byte order, each with selected version, depth and request path.
 * The same inputs always produce byte-identical strings, independent of repository version
 * listing order or thread scheduling. {@link #toString()} returns that canonical form.
 */
public final class ResolveResult {

    private final List<ResolvedNode> nodes;
    private final List<ResolutionWarning> warnings;
    private final Map<Coordinate, ResolvedNode> byCoordinate;
    private final String canonicalString;

    public ResolveResult(List<ResolvedNode> nodes, List<ResolutionWarning> warnings) {
        List<ResolvedNode> sorted = nodes.stream()
                .sorted((a, b) -> ByteOrder.compareUtf8Bytes(
                        a.coordinate().key(), b.coordinate().key()))
                .toList();
        this.nodes = sorted;
        this.warnings = warnings == null ? List.of() : List.copyOf(warnings);
        Map<Coordinate, ResolvedNode> map = new LinkedHashMap<>();
        for (ResolvedNode node : sorted) {
            map.put(node.coordinate(), node);
        }
        this.byCoordinate = Map.copyOf(map);
        String joined = sorted.stream()
                .map(ResolvedNode::toLine)
                .collect(Collectors.joining("\n"));
        // Non-empty listings end with a newline (one line per coordinate); an empty graph
        // renders as the empty string.
        this.canonicalString = joined.isEmpty() ? "" : joined + "\n";
    }

    /** Resolved nodes sorted by coordinate UTF-8 byte order. */
    public List<ResolvedNode> nodes() {
        return nodes;
    }

    /** Warnings in deterministic BFS encounter order (empty in FAIL mode after success). */
    public List<ResolutionWarning> warnings() {
        return warnings;
    }

    public ResolvedNode node(Coordinate coordinate) {
        return byCoordinate.get(coordinate);
    }

    public ResolvedNode node(String group, String name) {
        return byCoordinate.get(Coordinate.of(group, name));
    }

    public boolean contains(Coordinate coordinate) {
        return byCoordinate.containsKey(coordinate);
    }

    /** Stable, byte-identical rendering of the resolved graph. */
    public String toCanonicalString() {
        return canonicalString;
    }

    @Override
    public String toString() {
        return canonicalString;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ResolveResult that)) {
            return false;
        }
        return canonicalString.equals(that.canonicalString) && warnings.equals(that.warnings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(canonicalString, warnings);
    }
}
