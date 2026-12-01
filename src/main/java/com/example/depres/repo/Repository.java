package com.example.depres.repo;

import java.util.List;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Descriptor;

/**
 * The repository boundary: exactly two operations, as specified.
 *
 * <ol>
 *   <li>{@link #listVersions(Coordinate)} — all published version strings for a
 *       coordinate. The order is intentionally not guaranteed: the resolver sorts and
 *       compares versions itself, so an implementation returning versions in reverse
 *       order must yield the same resolution.</li>
 *   <li>{@link #readDescriptor(Coordinate, String)} — the descriptor of one published
 *       version, containing its own dependency declarations and its original raw bytes
 *       (the bytes hashed into the lock file).</li>
 * </ol>
 *
 * <p>Implementations may throw {@link RuntimeException} (the in-memory fakes and any
 * future HTTP-backed client); the resolver wraps failures with the request path.
 * Implementations must be safe for concurrent use when a single {@code Resolver} instance
 * is shared by multiple threads.
 */
public interface Repository {

    /**
     * Lists every published version string for {@code coordinate}; the returned list
     * order is unspecified and may differ between calls.
     */
    List<String> listVersions(Coordinate coordinate);

    /**
     * Reads the descriptor for {@code coordinate} at exactly {@code version} (the raw
     * version string selected by the resolver or pinned by the lock).
     */
    Descriptor readDescriptor(Coordinate coordinate, String version);
}
