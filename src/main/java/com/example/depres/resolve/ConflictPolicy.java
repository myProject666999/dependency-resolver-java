package com.example.depres.resolve;

/**
 * What the resolver does with hard-range violations found by the final check over the
 * retained graph.
 *
 * <ul>
 *   <li>{@link #FAIL} (default): throw {@link com.example.depres.error.VersionConflict}
 *       on the first violating request in deterministic BFS order. This keeps every
 *       produced result/lock consistent with all declared hard contracts.</li>
 *   <li>{@link #WARN}: do not throw; collect structured
 *       {@link ResolutionWarning}s on the {@link ResolveResult} and continue. The
 *       resolved graph and selected versions are still returned.</li>
 * </ul>
 *
 * <p>Locked resolution is stricter by specification: a lock-pinned version violating a
 * hard range always raises {@link com.example.depres.error.LockStale}, regardless of
 * this policy.
 */
public enum ConflictPolicy {
    FAIL,
    WARN
}
