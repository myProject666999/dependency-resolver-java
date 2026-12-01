package com.example.depres.model;

import java.util.Objects;

import com.example.depres.error.InvalidRange;
import com.example.depres.error.InvalidVersion;

/**
 * A mathematical version interval used by hard requirements.
 *
 * <p>Supported spellings (whitespace around bounds is tolerated):
 * <ul>
 *   <li>{@code [1.0,2.0)} / {@code [1.0,2.0]} / {@code (1.0,2.0]} / {@code (1.0,2.0)};</li>
 *   <li>{@code [1.5]} — a single version in square brackets, exact constraint {@code [1.5,1.5]};</li>
 *   <li>open-ended sides: {@code [1.0,)} , {@code (,1.5]} (the latter is the form used in the spec).</li>
 * </ul>
 * Bound membership uses {@link Version#compareTo} with the task's qualifier ordering, so
 * {@code [1.0,2.0)} contains {@code 2.0-rc1} (the rc qualifier ranks below the final
 * {@code 2.0}).
 *
 * <p>Invalid syntax or a lower bound greater than the upper bound (including an empty
 * interval of equal open boundaries) raises {@link InvalidRange}; the resolver annotates
 * the declaration path.
 */
public final class VersionRange {

    private final String raw;
    private final Version lower;          // null means -infinity
    private final boolean lowerInclusive; // true for '['
    private final Version upper;          // null means +infinity
    private final boolean upperInclusive; // true for ']'

    private VersionRange(String raw, Version lower, boolean lowerInclusive,
                         Version upper, boolean upperInclusive) {
        this.raw = raw;
        this.lower = lower;
        this.lowerInclusive = lowerInclusive;
        this.upper = upper;
        this.upperInclusive = upperInclusive;
    }

    /** Parses a range string without a path context (used by model-level callers). */
    public static VersionRange parse(String raw) {
        return parse(raw, null);
    }

    /**
     * Parses a range string; any failure is an {@link InvalidRange} carrying {@code path}
     * (the rendered request path of the declaring request).
     */
    public static VersionRange parse(String raw, String path) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidRange(String.valueOf(raw), "区间为空", path);
        }
        String s = raw.trim();
        if (s.length() < 2) {
            throw invalid(raw, path, "区间长度不足");
        }
        char open = s.charAt(0);
        char close = s.charAt(s.length() - 1);
        if (open != '[' && open != '(') {
            throw invalid(raw, path, "左边界必须是 '[' 或 '('，实际为 '" + open + "'");
        }
        if (close != ']' && close != ')') {
            throw invalid(raw, path, "缺少右括号或右边界符号非法（应为 ']' 或 ')'），实际结尾为 '" + close + "'");
        }
        String inner = s.substring(1, s.length() - 1).trim();
        int comma = inner.indexOf(',');
        if (comma < 0) {
            // Single-bound form: only [version] (exact) is defined by the spec.
            if (open != '[' || close != ']') {
                throw invalid(raw, path, "无逗号区间只支持 [版本] 精确写法，例如 [1.5]");
            }
            Version v = parseBound(raw, inner, path);
            return new VersionRange(raw, v, true, v, true);
        }
        if (inner.indexOf(',', comma + 1) >= 0) {
            throw invalid(raw, path, "区间内逗号过多");
        }
        String lowerText = inner.substring(0, comma).trim();
        String upperText = inner.substring(comma + 1).trim();

        Version lower = lowerText.isEmpty() ? null : parseBound(raw, lowerText, path);
        Version upper = upperText.isEmpty() ? null : parseBound(raw, upperText, path);

        if (lower != null && upper != null) {
            int cmp = lower.compareTo(upper);
            if (cmp > 0) {
                throw invalid(raw, path, "下界 " + lower.raw() + " 高于上界 " + upper.raw());
            }
            if (cmp == 0 && (!lowerInclusive(open) || !upperInclusive(close))) {
                throw invalid(raw, path, "区间为空：相等边界 " + lower.raw()
                        + " 中至少有一端是开区间");
            }
        }
        return new VersionRange(raw, lower, open == '[', upper, close == ']');
    }

    private static Version parseBound(String rangeRaw, String bound, String path) {
        try {
            return Version.parse(bound, path);
        } catch (InvalidVersion e) {
            throw new InvalidRange(rangeRaw, "区间边界版本非法: " + e.getMessage(), path, e);
        }
    }

    private static boolean lowerInclusive(char open) {
        return open == '[';
    }

    private static boolean upperInclusive(char close) {
        return close == ']';
    }

    private static InvalidRange invalid(String raw, String path, String reason) {
        return new InvalidRange(raw, reason, path);
    }

    /** Whether {@code version} lies inside this interval according to mathematical endpoint rules. */
    public boolean contains(Version version) {
        Objects.requireNonNull(version, "version");
        if (lower != null) {
            int cmp = version.compareTo(lower);
            if (lowerInclusive ? cmp < 0 : cmp <= 0) {
                return false;
            }
        }
        if (upper != null) {
            int cmp = version.compareTo(upper);
            if (upperInclusive ? cmp > 0 : cmp >= 0) {
                return false;
            }
        }
        return true;
    }

    /** Selects the highest version among {@code candidates} contained in this range. */
    public Version highestContained(Iterable<Version> candidates) {
        Version best = null;
        for (Version v : candidates) {
            if (contains(v) && (best == null || v.compareTo(best) > 0)) {
                best = v;
            }
        }
        return best;
    }

    public String raw() {
        return raw;
    }

    public Version lower() {
        return lower;
    }

    public Version upper() {
        return upper;
    }

    public boolean lowerInclusive() {
        return lowerInclusive;
    }

    public boolean upperInclusive() {
        return upperInclusive;
    }

    @Override
    public String toString() {
        return raw;
    }
}
