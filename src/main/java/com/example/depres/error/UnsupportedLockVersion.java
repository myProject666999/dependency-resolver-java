package com.example.depres.error;

/**
 * The lock file header declares a format version newer than this implementation understands
 * (current version is {@code 1}, header {@code # depres-lock v1}).
 */
public final class UnsupportedLockVersion extends LockException {

    private final int foundVersion;
    private final int supportedVersion;

    public UnsupportedLockVersion(int foundVersion, int supportedVersion) {
        super("不支持的锁文件版本: 头声明 v" + foundVersion
                + "，本实现只支持 v" + supportedVersion + "（# depres-lock v" + supportedVersion + "）。");
        this.foundVersion = foundVersion;
        this.supportedVersion = supportedVersion;
    }

    public int foundVersion() {
        return foundVersion;
    }

    public int supportedVersion() {
        return supportedVersion;
    }
}
