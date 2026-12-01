package com.example.depres.model;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.depres.error.InvalidVersion;

/**
 * A version string with the task's grammar and ordering rules.
 *
 * <p>Grammar: dot-separated numeric core segments, optionally followed by a single
 * {@code -qualifier[number]} suffix where the qualifier is exactly one of
 * {@code alpha}, {@code beta}, {@code rc}, {@code sp} and the optional number defaults
 * to {@code 0}. Anything else is {@link InvalidVersion}.
 *
 * <p>Ordering ({@link #compareTo}):
 * <ol>
 *   <li>numeric core segments compared numerically with missing segments zero-padded to
 *       the same length, so {@code 1.0} and {@code 1.0.0} are equal;</li>
 *   <li>qualifier rank: {@code alpha(0) < beta(1) < rc(2) < no-qualifier(3) < sp(4)};
 *       hence {@code 1.0-rc1 < 1.0 < 1.0-sp1};</li>
 *   <li>the qualifier's trailing number (default 0) compared numerically.</li>
 * </ol>
 * Comparison is a total order that is consistent with {@link #equals(Object)}: two
 * distinct raw strings such as {@code 1.0} and {@code 1.0.0} compare equal. The resolver
 * treats simultaneous publication of such a pair as {@code AmbiguousVersion}.
 */
public final class Version implements Comparable<Version> {

    private static final Pattern VERSION_PATTERN =
            Pattern.compile("^(\\d+(?:\\.\\d+)*)(?:-(alpha|beta|rc|sp)(\\d*))?$");

    /** Qualifier ordering from lowest to highest; {@link #NONE} means no suffix. */
    public enum Qualifier {
        ALPHA("alpha", 0),
        BETA("beta", 1),
        RC("rc", 2),
        NONE("", 3),
        SP("sp", 4);

        private final String token;
        private final int rank;

        Qualifier(String token, int rank) {
            this.token = token;
            this.rank = rank;
        }

        public String token() {
            return token;
        }

        public int rank() {
            return rank;
        }

        static Qualifier fromToken(String token) {
            if (token == null) {
                return NONE;
            }
            for (Qualifier q : values()) {
                if (q.token.equals(token)) {
                    return q;
                }
            }
            throw new IllegalArgumentException("未知限定词: " + token);
        }
    }

    private final String raw;
    private final List<BigInteger> core;
    private final Qualifier qualifier;
    private final BigInteger qualifierNumber;

    private Version(String raw, List<BigInteger> core, Qualifier qualifier, BigInteger qualifierNumber) {
        this.raw = raw;
        this.core = List.copyOf(core);
        this.qualifier = qualifier;
        this.qualifierNumber = qualifierNumber;
    }

    /** Parses a version string; throws {@link InvalidVersion} for any other spelling. */
    public static Version parse(String raw) {
        return parse(raw, null);
    }

    /** Parses with an optional rendered path attached to the failure message. */
    public static Version parse(String raw, String path) {
        if (raw == null) {
            throw new InvalidVersion("<null>", "版本字符串为 null", path);
        }
        Matcher m = VERSION_PATTERN.matcher(raw);
        if (!m.matches()) {
            throw new InvalidVersion(raw, "应为点分数字段，可带 -alpha|beta|rc|sp 加可选数字 后缀", path);
        }
        List<BigInteger> core = new ArrayList<>();
        for (String segment : m.group(1).split("\\.", -1)) {
            try {
                core.add(new BigInteger(segment));
            } catch (NumberFormatException e) {
                throw new InvalidVersion(raw, "数字段无法解析: " + segment, path);
            }
        }
        Qualifier qualifier = Qualifier.fromToken(m.group(2));
        String digits = m.group(3);
        BigInteger qn = (digits == null || digits.isEmpty()) ? BigInteger.ZERO : new BigInteger(digits);
        return new Version(raw, core, qualifier, qn);
    }

    public String raw() {
        return raw;
    }

    public List<BigInteger> coreSegments() {
        return core;
    }

    public Qualifier qualifier() {
        return qualifier;
    }

    public BigInteger qualifierNumber() {
        return qualifierNumber;
    }

    /**
     * A normalized comparison key used in diagnostics, e.g. {@code 1.0.0-rc1}.
     * Core segments are not re-padded here; this is only for human-readable messages.
     */
    public String compareKey() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < core.size(); i++) {
            if (i > 0) {
                sb.append('.');
            }
            sb.append(core.get(i));
        }
        if (qualifier != Qualifier.NONE) {
            sb.append('-').append(qualifier.token()).append(qualifierNumber);
        }
        return sb.toString();
    }

    @Override
    public int compareTo(Version other) {
        Objects.requireNonNull(other, "other version");
        int width = Math.max(core.size(), other.core.size());
        for (int i = 0; i < width; i++) {
            BigInteger a = i < core.size() ? core.get(i) : BigInteger.ZERO;
            BigInteger b = i < other.core.size() ? other.core.get(i) : BigInteger.ZERO;
            int cmp = a.compareTo(b);
            if (cmp != 0) {
                return cmp;
            }
        }
        int q = qualifier.rank - other.qualifier.rank;
        if (q != 0) {
            return q;
        }
        return qualifierNumber.compareTo(other.qualifierNumber);
    }

    /**
     * Equality follows {@link #compareTo} (normalized), so {@code 1.0} equals {@code 1.0.0}.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Version v)) {
            return false;
        }
        return compareTo(v) == 0;
    }

    @Override
    public int hashCode() {
        // Normalized identity consistent with compareTo/equals: strip trailing zero core
        // segments so that 1.0, 1.0.0 and 1 all share a hash, then include qualifier.
        List<BigInteger> canonical = new ArrayList<>(core);
        while (canonical.size() > 1 && canonical.get(canonical.size() - 1).signum() == 0) {
            canonical.remove(canonical.size() - 1);
        }
        return Objects.hash(canonical, qualifier.rank, qualifierNumber);
    }

    @Override
    public String toString() {
        return raw;
    }
}
