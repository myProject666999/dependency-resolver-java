package com.example.depres.error;

import java.nio.file.Path;

/**
 * Writing the lock file failed (for example the target directory is not writable).
 * The atomic write protocol (temp file in the same directory + rename) guarantees that
 * an existing lock file at the target path is left untouched.
 */
public final class LockWriteException extends LockException {

    private final Path path;

    public LockWriteException(Path path, Throwable cause) {
        super("写入锁文件失败: " + path + "（旧文件保持不变）: " + cause.getMessage(), cause);
        this.path = path;
    }

    public Path path() {
        return path;
    }
}
