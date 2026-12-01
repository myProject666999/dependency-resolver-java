package com.example.depres.error;

/**
 * Base type for lock-file problems: {@link UnsupportedLockVersion}, {@link CorruptLock},
 * {@link LockStale}, {@link ChecksumMismatch}.
 */
public sealed class LockException extends DepresException
        permits UnsupportedLockVersion, CorruptLock, LockStale, ChecksumMismatch, LockWriteException {

    protected LockException(String message) {
        super(message);
    }

    protected LockException(String message, Throwable cause) {
        super(message, cause);
    }
}
