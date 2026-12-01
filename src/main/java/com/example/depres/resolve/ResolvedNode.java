package com.example.depres.resolve;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Descriptor;
import com.example.depres.model.Version;

/**
 * One entry of a resolved result: a coordinate with its finally selected version, the depth
 * of the winning request (root direct dependencies have depth 1), the request path of
 * that winning request, and the descriptor that was read for the selected version (its
 * raw bytes feed the lock checksum).
 *
 * <p>Nodes are produced sorted by coordinate byte order in {@link ResolveResult#nodes()}.
 */
public final class ResolvedNode {

    private final Coordinate coordinate;
    private final Version selectedVersion;
    private final int depth;
    private final RequestPath path;
    private final String winningRequirementRaw;
    private final Descriptor descriptor;

    public ResolvedNode(Coordinate coordinate, Version selectedVersion, int depth,
                       RequestPath path, String winningRequirementRaw, Descriptor descriptor) {
        this.coordinate = coordinate;
        this.selectedVersion = selectedVersion;
        this.depth = depth;
        this.path = path;
        this.winningRequirementRaw = winningRequirementRaw;
        this.descriptor = descriptor;
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public Version selectedVersion() {
        return selectedVersion;
    }

    /** Depth of the winning request (1 for a root direct dependency). */
    public int depth() {
        return depth;
    }

    /** Path from the root to the winning request for this coordinate. */
    public RequestPath path() {
        return path;
    }

    /** Raw requirement text of the winning request (soft version or hard interval). */
    public String winningRequirementRaw() {
        return winningRequirementRaw;
    }

    /** The descriptor read for the selected version (never {@code null}). */
    public Descriptor descriptor() {
        return descriptor;
    }

    /** Deterministic one-line rendering used by {@link ResolveResult#toCanonicalString()}. */
    public String toLine() {
        return coordinate.key() + ":" + selectedVersion.raw()
                + " depth=" + depth
                + " path=" + path.render();
    }

    @Override
    public String toString() {
        return toLine();
    }
}
