package com.example.depres.error;

/**
 * A hard version range is syntactically or semantically invalid (missing closing bracket,
 * unknown boundary symbol, too many commas, invalid boundary version, lower bound greater
 * than upper bound, or an empty interval with equal open boundaries).
 *
 * <p>The error always carries the rendered request path of the declaration that contains
 * the range, as required by the specification.
 */
public final class InvalidRange extends DepresException {

    private final String raw;
    private final String path;
    private final String reason;

    public InvalidRange(String raw, String reason, String path) {
        super(buildMessage(raw, reason, path));
        this.raw = raw;
        this.path = path;
        this.reason = reason;
    }

    public InvalidRange(String raw, String reason, String path, Throwable cause) {
        super(buildMessage(raw, reason, path), cause);
        this.raw = raw;
        this.path = path;
        this.reason = reason;
    }

    public String raw() {
        return raw;
    }

    public String path() {
        return path;
    }

    public String reason() {
        return reason;
    }

    static String buildMessage(String raw, String reason, String path) {
        StringBuilder sb = new StringBuilder("非法版本区间: \"").append(raw).append('"');
        if (reason != null && !reason.isEmpty()) {
            sb.append("（").append(reason).append('）');
        }
        if (path != null) {
            sb.append("；声明所在路径: ").append(path);
        }
        return sb.toString();
    }
}
