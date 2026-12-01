package com.example.depres.model;

import java.util.Objects;

/**
 * An exclusion pattern written {@code group:name}, where either component may be
 * {@code *} (wildcard). {@code *:*} excludes every coordinate.
 *
 * <p>Exclusions are path-scoped: an exclusion accumulated on a request path only filters
 * dependencies expanded below that path.
 */
public final class Exclusion {

    public static final String WILDCARD = "*";
    public static final Exclusion ALL = new Exclusion(WILDCARD, WILDCARD);

    private final String groupPattern;
    private final String namePattern;

    public Exclusion(String groupPattern, String namePattern) {
        if (groupPattern == null || groupPattern.isBlank() || namePattern == null || namePattern.isBlank()) {
            throw new IllegalArgumentException("排除项必须写成 组:名称，且组、名称不能为空");
        }
        if (groupPattern.contains(":") || namePattern.contains(":")) {
            throw new IllegalArgumentException("排除项的组与名称不能包含冒号");
        }
        this.groupPattern = groupPattern;
        this.namePattern = namePattern;
    }

    /** Parses an exclusion token such as {@code g:C}, {@code g:*}, {@code *:C}, {@code *:*}. */
    public static Exclusion parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("排除项文本为 null");
        }
        int colon = text.indexOf(':');
        if (colon <= 0 || colon == text.length() - 1 || text.indexOf(':', colon + 1) >= 0) {
            throw new IllegalArgumentException("非法排除项（应为 组:名称，名称可为 *）: " + text);
        }
        return new Exclusion(text.substring(0, colon), text.substring(colon + 1));
    }

    public String groupPattern() {
        return groupPattern;
    }

    public String namePattern() {
        return namePattern;
    }

    /** Whether this pattern excludes the given coordinate. */
    public boolean matches(Coordinate coordinate) {
        return matchesComponent(groupPattern, coordinate.group())
                && matchesComponent(namePattern, coordinate.name());
    }

    private static boolean matchesComponent(String pattern, String value) {
        return WILDCARD.equals(pattern) || pattern.equals(value);
    }

    public String token() {
        return groupPattern + ":" + namePattern;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Exclusion e)) {
            return false;
        }
        return groupPattern.equals(e.groupPattern) && namePattern.equals(e.namePattern);
    }

    @Override
    public int hashCode() {
        return Objects.hash(groupPattern, namePattern);
    }

    @Override
    public String toString() {
        return token();
    }
}
