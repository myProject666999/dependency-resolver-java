package com.example.depres.resolve;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.example.depres.model.Coordinate;

/**
 * The request path from the root to a dependency request. The root itself is implicit;
 * each {@link Step} is one edge declaration (the coordinate and the raw requirement text
 * as declared on that edge).
 *
 * <p>Rendered form (used in error messages and the deterministic result listing):
 * {@code root -> g:A:1.0 -> g:B:1.0 -> g:A:[2.0]}.
 *
 * <p>Paths are immutable; {@link #extend} returns a new path.
 */
public final class RequestPath {

    /** One edge on a path: the requested coordinate and its raw requirement string. */
    public record Step(Coordinate coordinate, String requirementRaw) {
        public Step {
            Objects.requireNonNull(coordinate);
            Objects.requireNonNull(requirementRaw);
        }

        /** Rendered edge token, e.g. {@code g:A:1.0} or {@code g:A:[2.0]}. */
        public String render() {
            return coordinate.key() + ":" + requirementRaw;
        }
    }

    public static final RequestPath ROOT = new RequestPath(List.of());

    private final List<Step> steps;

    private RequestPath(List<Step> steps) {
        this.steps = List.copyOf(steps);
    }

    /** A path consisting of a single root direct-dependency edge. */
    public static RequestPath of(Coordinate coordinate, String requirementRaw) {
        return new RequestPath(List.of(new Step(coordinate, requirementRaw)));
    }

    /** Appends one edge and returns the new path. */
    public RequestPath extend(Coordinate coordinate, String requirementRaw) {
        List<Step> next = new ArrayList<>(steps.size() + 1);
        next.addAll(steps);
        next.add(new Step(coordinate, requirementRaw));
        return new RequestPath(next);
    }

    public List<Step> steps() {
        return steps;
    }

    /** The last step's coordinate (the request this path leads to). */
    public Coordinate target() {
        if (steps.isEmpty()) {
            throw new IllegalStateException("根路径没有目标坐标");
        }
        return steps.get(steps.size() - 1).coordinate();
    }

    /** Depth of the request at the end of this path: root direct dependencies are depth 1. */
    public int depth() {
        return steps.size();
    }

    /** {@code root -> g:A:1.0 -> ...} */
    public String render() {
        if (steps.isEmpty()) {
            return "root";
        }
        StringBuilder sb = new StringBuilder("root");
        for (Step step : steps) {
            sb.append(" -> ").append(step.render());
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return render();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RequestPath other)) {
            return false;
        }
        return steps.equals(other.steps);
    }

    @Override
    public int hashCode() {
        return steps.hashCode();
    }
}
