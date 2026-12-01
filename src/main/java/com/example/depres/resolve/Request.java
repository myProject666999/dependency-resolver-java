package com.example.depres.resolve;

import java.util.List;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Exclusion;
import com.example.depres.model.Requirement;

/**
 * An internal BFS request: one occurrence of a coordinate in the traversal, carrying the
 * parsed requirement, its full root path, its depth and the exclusions accumulated along
 * the path <em>including</em> the exclusion list declared on this request's own edge.
 *
 * <p>Each traversal creates a fresh set of requests, so the stateless public
 * {@link Resolver} is safe under concurrency.
 */
record Request(long sequence,
               Coordinate coordinate,
               String requirementRaw,
               Requirement requirement,
               RequestPath path,
               int depth,
               List<Exclusion> pathExclusions) {

    Request {
        pathExclusions = pathExclusions == null ? List.of() : List.copyOf(pathExclusions);
    }

    boolean isHard() {
        return requirement.hard();
    }
}
