package com.example.depres.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redacts credentials embedded in repository addresses or upstream error text.
 *
 * <p>A repository address may carry {@code user:password@} user info, e.g.
 * {@code https://ci:tok en@repo.example/maven} (without the space). Such material must
 * never reach resolver error messages or logs. The redactor replaces the whole user-info
 * component (everything between the scheme's {@code //} and the next {@code @}) with
 * {@code ***}; a bare {@code user:password@host} form (no scheme) is handled as well.
 *
 * <p>The redactor is deliberately conservative: it only rewrites text that looks like
 * user-info followed by {@code @}; ordinary dependency coordinates such as {@code g:A}
 * are untouched because they contain no {@code @}.
 */
public final class SecretRedactor {

    // scheme://userinfo@  — userinfo may contain ':', and must not contain '/' or '@'.
    private static final Pattern URL_USERINFO =
            Pattern.compile("(?i)([a-z][a-z0-9+.-]{0,15}://)[^/\\s@]*@");

    // Bare user:password@host (no scheme). Require a colon inside the user part so that
    // plain "name@host" email-like text is not rewritten.
    private static final Pattern BARE_USERINFO =
            Pattern.compile("(?<![\\w:/@.])([A-Za-z0-9._%\\-]+):[^@/\\s]+@");

    // Credential detectors require the user:password shape (a colon inside user-info),
    // so the redacted form "***@host" is not itself reported as a credential.
    private static final Pattern CREDENTIAL_URL =
            Pattern.compile("(?i)[a-z][a-z0-9+.-]{0,15}://[^/\\s@:]+:[^/\\s@]+@");
    private static final Pattern CREDENTIAL_BARE =
            Pattern.compile("(?<![\\w:/@.])([A-Za-z0-9._%\\-]+):[^@/\\s]+@");

    private SecretRedactor() {
    }

    /**
     * Returns {@code text} with any {@code user:password@} credential component replaced
     * by {@code ***@}. {@code null} is returned as {@code null}.
     */
    public static String redact(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String out = text;
        Matcher url = URL_USERINFO.matcher(out);
        StringBuilder sb = new StringBuilder(out.length());
        while (url.find()) {
            url.appendReplacement(sb, Matcher.quoteReplacement(url.group(1) + "***@"));
        }
        url.appendTail(sb);
        out = sb.toString();

        Matcher bare = BARE_USERINFO.matcher(out);
        sb.setLength(0);
        while (bare.find()) {
            bare.appendReplacement(sb, Matcher.quoteReplacement("***@"));
        }
        bare.appendTail(sb);
        return sb.toString();
    }

    /**
     * Returns {@code true} if the given text contains a credential-looking
     * {@code user:password@} component. The redacted form produced by {@link #redact}
     * ({@code ***@host}) does not match.
     */
    public static boolean containsCredential(String text) {
        if (text == null) {
            return false;
        }
        return CREDENTIAL_URL.matcher(text).find() || CREDENTIAL_BARE.matcher(text).find();
    }
}
