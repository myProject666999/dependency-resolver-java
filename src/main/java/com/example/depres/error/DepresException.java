package com.example.depres.error;

/**
 * Base type for every checked-by-contract failure raised by the dependency resolver.
 *
 * <p>The resolver never throws raw {@link IllegalArgumentException} for domain errors:
 * callers can catch {@code DepresException} and distinguish the specific failure modes
 * ({@link InvalidVersion}, {@link InvalidRange}, {@link VersionConflict},
 * {@link LockStale}, {@link ChecksumMismatch}, {@link UnsupportedLockVersion},
 * {@link CorruptLock}, {@link RepositoryAccessException}, {@link AmbiguousVersion},
 * {@link NoVersionInRange}).
 */
public sealed class DepresException extends RuntimeException
        permits InvalidVersion, InvalidRange, VersionConflict, LockException,
        RepositoryAccessException, AmbiguousVersion, NoVersionInRange {

    public DepresException(String message) {
        super(message);
    }

    public DepresException(String message, Throwable cause) {
        super(message, cause);
    }
}
