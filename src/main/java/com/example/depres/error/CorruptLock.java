package com.example.depres.error;

import java.nio.file.Path;

/**
 * The lock file cannot be trusted as a well-formed v1 lock: missing header, missing or
 * malformed final {@code # digest} line, digest mismatch, unparseable rows, duplicate
 * coordinates, or unexpected trailing content after the digest line.
 */
public final class CorruptLock extends LockException {

    private final Path path;

    public CorruptLock(String message) {
        this(null, message, null);
    }

    public CorruptLock(Path path, String message) {
        this(path, message, null);
    }

    public CorruptLock(Path path, String message, Throwable cause) {
        super((path == null ? "" : "锁文件损坏 " + path + ": ") + message, cause);
        this.path = path;
    }

    public Path path() {
        return path;
    }
}
