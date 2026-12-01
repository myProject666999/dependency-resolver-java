package com.example.depres.error;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;

/**
 * The SHA-256 of the descriptor raw bytes currently served by the repository for a
 * lock-pinned version differs from the digest recorded in the lock file.
 *
 * <p>This is a hard failure: the resolver must not fall back to re-resolving or to another
 * version, because the lock's integrity contract is broken (repository content changed or
 * the lock was tampered with).
 */
public final class ChecksumMismatch extends LockException {

    private final Coordinate coordinate;
    private final Version version;
    private final String expectedSha256;
    private final String actualSha256;

    public ChecksumMismatch(Coordinate coordinate, Version version,
                            String expectedSha256, String actualSha256) {
        super("校验和不匹配 (ChecksumMismatch): " + coordinate.key() + ":" + version.raw()
                + " 锁中记录 sha256=" + expectedSha256
                + "，仓库描述实际 sha256=" + actualSha256
                + "；不得悄悄重新解析，请重新生成锁文件或核对仓库内容。");
        this.coordinate = coordinate;
        this.version = version;
        this.expectedSha256 = expectedSha256;
        this.actualSha256 = actualSha256;
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public Version version() {
        return version;
    }

    public String expectedSha256() {
        return expectedSha256;
    }

    public String actualSha256() {
        return actualSha256;
    }
}
