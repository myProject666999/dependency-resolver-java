package com.example.depres.error;

/**
 * A version string does not match the supported grammar: dot-separated numeric
 * segments, optionally followed by a single {@code -qualifier[number]} suffix where
 * qualifier is one of {@code alpha}, {@code beta}, {@code rc}, {@code sp}.
 *
 * <p>When the offending string appears inside a version range boundary the resolver
 * reports {@link InvalidRange} instead (the range declaration is the unit that carries
 * the path).
 */
public final class InvalidVersion extends DepresException {

    private final String raw;
    private final String path;

    public InvalidVersion(String raw, String reason) {
        this(raw, reason, null);
    }

    public InvalidVersion(String raw, String reason, String path) {
        super(buildMessage(raw, reason, path));
        this.raw = raw;
        this.path = path;
    }

    public String raw() {
        return raw;
    }

    /** Rendered request path (e.g. {@code root -> g:A:1.0 -> g:C:[1.0]}), or {@code null}. */
    public String path() {
        return path;
    }

    static String buildMessage(String raw, String reason, String path) {
        StringBuilder sb = new StringBuilder("非法版本号: \"").append(raw).append('"');
        if (reason != null && !reason.isEmpty()) {
            sb.append("（").append(reason).append('）');
        }
        if (path != null) {
            sb.append("；声明路径: ").append(path);
        }
        return sb.toString();
    }
}
