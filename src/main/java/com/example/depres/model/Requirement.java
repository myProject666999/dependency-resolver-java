package com.example.depres.model;

import com.example.depres.error.InvalidRange;
import com.example.depres.error.InvalidVersion;

/**
 * A version requirement declared on a dependency.
 *
 * <p>Two forms exist:
 * <ul>
 *   <li>{@link Soft} — a bare version string such as {@code 1.0}; a preference that
 *       selects exactly that version when the request wins mediation. Soft requirements
 *       never trigger the post-resolution conflict check;</li>
 *   <li>{@link Hard} — a mathematical interval such as {@code [1.0,2.0)} or {@code [1.5]};
 *       a hard constraint. When the request wins, the highest published version inside the
 *       interval is selected; after traversal every retained hard request is checked
 *       against the final selected version.</li>
 * </ul>
 */
public sealed interface Requirement permits Requirement.Soft, Requirement.Hard {

    /** The original declaration text. */
    String raw();

    /** Whether this is a hard interval constraint. */
    boolean hard();

    /**
     * Parses a requirement without path context. Malformed bare versions throw
     * {@link InvalidVersion}; malformed intervals throw {@link InvalidRange} with a
     * {@code null} path (the resolver re-parses with the request path for its errors).
     */
    static Requirement parse(String raw) {
        return parse(raw, null);
    }

    /**
     * Parses a requirement, attaching {@code path} to any range/version error so that
     * {@link InvalidRange} carries the declaration's path as required.
     */
    static Requirement parse(String raw, String path) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidVersion(String.valueOf(raw), "版本要求为空", path);
        }
        String s = raw.trim();
        if (s.charAt(0) == '[' || s.charAt(0) == '(') {
            return new Hard(VersionRange.parse(s, path), s);
        }
        return new Soft(Version.parse(s, path), s);
    }

    /** A soft (preference) requirement naming one exact version. */
    record Soft(Version version, String raw) implements Requirement {
        @Override
        public boolean hard() {
            return false;
        }
    }

    /** A hard interval constraint. */
    record Hard(VersionRange range, String raw) implements Requirement {
        @Override
        public boolean hard() {
            return true;
        }
    }
}
