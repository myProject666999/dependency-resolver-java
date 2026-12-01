package com.example.depres.error;

import com.example.depres.model.Coordinate;
import com.example.depres.util.SecretRedactor;

/**
 * The repository failed while listing versions or reading a descriptor. The resolver
 * aborts the whole resolution; the message carries the coordinate and the request path
 * from the root to the failing request. Any credential-looking material (for example
 * {@code user:password@} in a repository address embedded in the upstream message) is
 * redacted before the cause message is embedded.
 */
public final class RepositoryAccessException extends DepresException {

    private final Coordinate coordinate;
    private final String version;
    private final String path;

    public RepositoryAccessException(Coordinate coordinate, String version, String path,
                                     String operation, Throwable cause) {
        super(buildMessage(coordinate, version, path, operation, cause), cause);
        this.coordinate = coordinate;
        this.version = version;
        this.path = path;
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public String version() {
        return version;
    }

    public String path() {
        return path;
    }

    private static String buildMessage(Coordinate coordinate, String version, String path,
                                       String operation, Throwable cause) {
        StringBuilder sb = new StringBuilder("仓库访问失败: ").append(operation)
                .append(" 坐标 ").append(coordinate.key());
        if (version != null) {
            sb.append(':').append(version);
        }
        if (path != null) {
            sb.append("；从根到该坐标的路径: ").append(path);
        }
        if (cause != null && cause.getMessage() != null) {
            sb.append("；上游原因: ").append(SecretRedactor.redact(cause.getMessage()));
        }
        return sb.toString();
    }
}
