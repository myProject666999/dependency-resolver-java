package com.example.depres.resolve;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.depres.error.AmbiguousVersion;
import com.example.depres.error.ChecksumMismatch;
import com.example.depres.error.LockStale;
import com.example.depres.error.NoVersionInRange;
import com.example.depres.error.RepositoryAccessException;
import com.example.depres.model.Coordinate;
import com.example.depres.model.Dependency;
import com.example.depres.model.Descriptor;
import com.example.depres.model.Exclusion;
import com.example.depres.model.Requirement;
import com.example.depres.model.Version;
import com.example.depres.model.VersionRange;
import com.example.depres.lock.LockEntry;
import com.example.depres.lock.LockFile;
import com.example.depres.repo.Repository;
import com.example.depres.util.ByteOrder;
import com.example.depres.util.Digests;

/**
 * The deterministic breadth-first mediation engine. A fresh instance is created per
 * {@link Resolver#resolve} call, so the stateless public {@link Resolver} is safe to share
 * across threads.
 *
 * <p>Traversal rules implemented here:
 * <ul>
 *   <li>root direct dependencies are depth 1 and are seeded in declaration order;</li>
 *   <li>FIFO BFS: the first polled request for a coordinate is the shallowest; ties keep
 *       BFS/declaration order, i.e. the earlier request wins ("最近者胜出");</li>
 *   <li>only the winning request's selected version is chosen and its descriptor read and
 *       expanded; every later request for the same coordinate is a loser: no version
 *       selection side effects beyond what was done, no descriptor read, subtree dropped
 *       (cycles terminate naturally);</li>
 *   <li>exclusions accumulate along each path and filter only that path's child
 *       declarations;</li>
 *   <li>after traversal every retained request's hard range is checked against the final
 *       selected version; violations raise {@link com.example.depres.error.VersionConflict}
 *       or become warnings; under a lock they become {@link LockStale}.</li>
 * </ul>
 */
final class ResolutionEngine {

    private final Repository repository;
    private final ResolveOptions options;
    private final LockFile lock; // null for unlocked resolution

    ResolutionEngine(Repository repository, ResolveOptions options, LockFile lock) {
        this.repository = repository;
        this.options = options;
        this.lock = lock;
    }

    ResolveResult run(List<Dependency> rootDependencies) {
        Deque<Request> queue = new ArrayDeque<>();
        Map<Coordinate, Winner> winners = new LinkedHashMap<>();
        List<Request> encountered = new ArrayList<>();
        List<ResolutionWarning> warnings = new ArrayList<>();
        long sequence = 0;

        // Seed the root's direct dependencies in declaration order (depth = 1).
        for (Dependency rootDep : rootDependencies) {
            RequestPath path = RequestPath.of(rootDep.coordinate(), rootDep.requirementRaw());
            Requirement requirement = rootDep.requirement(path.render());
            queue.add(new Request(sequence++, rootDep.coordinate(), rootDep.requirementRaw(),
                    requirement, path, 1, List.copyOf(rootDep.exclusions())));
        }

        while (!queue.isEmpty()) {
            Request request = queue.poll();
            encountered.add(request);

            Winner existing = winners.get(request.coordinate());
            if (existing != null) {
                // Mediation lost: the request's subtree is discarded wholesale and the
                // repository must not see a descriptor read for this request.
                continue;
            }

            Version selected = selectVersion(request);
            Descriptor descriptor = readDescriptorWithChecksum(request, selected);
            Winner winner = new Winner(request, selected, descriptor);
            winners.put(request.coordinate(), winner);

            // Expand only the winning node's subtree.
            for (Dependency child : descriptor.dependencies()) {
                if (isExcluded(child.coordinate(), request.pathExclusions())) {
                    continue;
                }
                RequestPath childPath = request.path().extend(child.coordinate(), child.requirementRaw());
                Requirement childRequirement = child.requirement(childPath.render());
                List<Exclusion> accumulated = new ArrayList<>(request.pathExclusions().size()
                        + child.exclusions().size());
                accumulated.addAll(request.pathExclusions());
                accumulated.addAll(child.exclusions());
                queue.add(new Request(sequence++, child.coordinate(), child.requirementRaw(),
                        childRequirement, childPath, request.depth() + 1, List.copyOf(accumulated)));
            }
        }

        // Final hard-constraint check over every request encountered from retained
        // subtrees (winners AND losing requests such as B->A:[2.0]). Requests inside
        // discarded loser subtrees were never created because their descriptors are
        // never read, so they are naturally excluded.
        List<LockStale.ConstraintViolation> lockViolations = new ArrayList<>();
        for (Request request : encountered) {
            if (!request.isHard()) {
                continue;
            }
            Version selected = winners.get(request.coordinate()).selected();
            VersionRange range = ((Requirement.Hard) request.requirement()).range();
            if (range.contains(selected)) {
                continue;
            }
            Winner winner = winners.get(request.coordinate());
            if (lock != null) {
                lockViolations.add(new LockStale.ConstraintViolation(
                        request.coordinate(), selected, range, winner.request().path(), request.path()));
            } else if (options.conflictPolicy() == ConflictPolicy.FAIL) {
                throw new com.example.depres.error.VersionConflict(
                        request.coordinate(), selected, range, winner.request().path(), request.path());
            } else {
                warnings.add(new ResolutionWarning(
                        request.coordinate(), selected, range, winner.request().path(), request.path()));
            }
        }

        if (lock != null) {
            List<Coordinate> graphNotLocked = new ArrayList<>();
            for (Coordinate coordinate : winners.keySet()) {
                if (lock.entry(coordinate) == null) {
                    graphNotLocked.add(coordinate);
                }
            }
            List<Coordinate> lockedAbsent = new ArrayList<>();
            for (LockEntry entry : lock.entries()) {
                if (!winners.containsKey(entry.coordinate())) {
                    lockedAbsent.add(entry.coordinate());
                }
            }
            graphNotLocked.sort((a, b) -> ByteOrder.compareUtf8Bytes(a.key(), b.key()));
            lockedAbsent.sort((a, b) -> ByteOrder.compareUtf8Bytes(a.key(), b.key()));
            if (!graphNotLocked.isEmpty() || !lockedAbsent.isEmpty() || !lockViolations.isEmpty()) {
                throw new LockStale(graphNotLocked, lockedAbsent, lockViolations);
            }
        }

        List<ResolvedNode> nodes = new ArrayList<>(winners.size());
        for (Winner winner : winners.values()) {
            Request request = winner.request();
            nodes.add(new ResolvedNode(request.coordinate(), winner.selected(), request.depth(),
                    request.path(), request.requirementRaw(), winner.descriptor()));
        }
        return new ResolveResult(nodes, warnings);
    }

    /**
     * Chooses the version for a winning request:
     * locked pin first (when the lock has the coordinate); otherwise a soft requirement's
     * exact version; otherwise the highest published version inside a hard interval.
     */
    private Version selectVersion(Request request) {
        if (lock != null) {
            LockEntry pinned = lock.entry(request.coordinate());
            if (pinned != null) {
                return pinned.version();
            }
            // No lock row for this coordinate: fall through to normal selection so the
            // full graph can be traversed; the missing-coordinate LockStale is reported
            // after traversal.
        }
        if (request.requirement() instanceof Requirement.Soft soft) {
            return soft.version();
        }
        Requirement.Hard hard = (Requirement.Hard) request.requirement();
        List<String> rawVersions;
        try {
            rawVersions = repository.listVersions(request.coordinate());
        } catch (RuntimeException e) {
            throw new RepositoryAccessException(request.coordinate(), null,
                    request.path().render(), "列出可用版本", e);
        }

        List<Version> parsed = new ArrayList<>(rawVersions.size());
        for (String raw : rawVersions) {
            // InvalidVersion carries the path for a malformed catalog entry.
            parsed.add(Version.parse(raw, request.path().render()));
        }

        // Two distinct strings that compare equal (1.0 vs 1.0.0) are an ambiguity:
        // never choose arbitrarily.
        for (int i = 0; i < parsed.size(); i++) {
            for (int j = i + 1; j < parsed.size(); j++) {
                if (parsed.get(i).compareTo(parsed.get(j)) == 0
                        && !rawVersions.get(i).equals(rawVersions.get(j))) {
                    throw new AmbiguousVersion(request.coordinate(), parsed.get(i), parsed.get(j));
                }
            }
        }

        Version best = hard.range().highestContained(parsed);
        if (best == null) {
            throw new NoVersionInRange(request.coordinate(), hard.range(), request.path(), rawVersions);
        }
        return best;
    }

    private Descriptor readDescriptorWithChecksum(Request request, Version selected) {
        Descriptor descriptor;
        try {
            descriptor = repository.readDescriptor(request.coordinate(), selected.raw());
        } catch (RuntimeException e) {
            throw new RepositoryAccessException(request.coordinate(), selected.raw(),
                    request.path().render(), "读取描述", e);
        }
        if (lock != null) {
            LockEntry pinned = lock.entry(request.coordinate());
            if (pinned != null) {
                String actual = Digests.sha256Hex(descriptor.rawBytes());
                if (!actual.equals(pinned.sha256())) {
                    throw new ChecksumMismatch(request.coordinate(), selected,
                            pinned.sha256(), actual);
                }
            }
        }
        return descriptor;
    }

    private static boolean isExcluded(Coordinate coordinate, List<Exclusion> exclusions) {
        for (Exclusion exclusion : exclusions) {
            if (exclusion.matches(coordinate)) {
                return true;
            }
        }
        return false;
    }

    /** The winning state for one coordinate. */
    private record Winner(Request request, Version selected, Descriptor descriptor) {
    }
}
