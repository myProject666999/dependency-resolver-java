package com.example.depres.lock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.depres.error.CorruptLock;
import com.example.depres.error.LockWriteException;
import com.example.depres.error.UnsupportedLockVersion;
import com.example.depres.model.Coordinate;
import com.example.depres.util.Digests;

/**
 * Reads and writes {@link LockFile}s.
 *
 * <p>Reading performs the full validation order required by the spec:
 * <ol>
 *   <li>header present and parseable; a version higher than {@code 1} raises
 *       {@link UnsupportedLockVersion};</li>
 *   <li>the final {@code # digest <64 hex>} line exists and the SHA-256 over the exact
 *       prefix bytes (header + rows, every line with its newline) matches, otherwise
 *       {@link CorruptLock};</li>
 *   <li>every row parses as {@code group:name:version sha256=<hex>} with a valid version
 *       and a unique coordinate, otherwise {@link CorruptLock}.</li>
 * </ol>
 *
 * <p>Writing is atomic: bytes go to a temp file in the same directory and are then moved
 * over the target. Any failure leaves a pre-existing target file byte-for-byte intact.
 */
public final class LockIO {

    private static final Pattern HEADER = Pattern.compile("^# depres-lock v(\\d+)$");
    private static final Pattern DIGEST_LINE =
            Pattern.compile("(?m)^# digest ([0-9a-fA-F]{64})\\r?\\n?$");
    private static final Pattern ENTRY_LINE =
            Pattern.compile("^([^:]+):([^:]+):([^ \\t]+) sha256=([0-9a-fA-F]{64})$");

    private LockIO() {
    }

    /** Reads and fully validates a lock file from disk. */
    public static LockFile read(Path path) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (IOException e) {
            throw new CorruptLock(path, "无法读取锁文件: " + e.getMessage(), e);
        }
        String text = new String(bytes, StandardCharsets.UTF_8);

        // 1) Header — checked first so a future-version header reports UnsupportedLockVersion
        //    even if the rest of the file is malformed.
        String firstLine = firstLine(text);
        Matcher header = HEADER.matcher(firstLine);
        if (!header.matches()) {
            throw new CorruptLock(path, "首行必须是 '" + LockFile.HEADER_PREFIX + LockFile.CURRENT_VERSION
                    + "'，实际首行: " + abbrev(firstLine));
        }
        int declaredVersion;
        try {
            declaredVersion = Integer.parseInt(header.group(1));
        } catch (NumberFormatException e) {
            throw new CorruptLock(path, "锁版本号无法解析: " + header.group(1));
        }
        if (declaredVersion > LockFile.CURRENT_VERSION) {
            throw new UnsupportedLockVersion(declaredVersion, LockFile.CURRENT_VERSION);
        }
        if (declaredVersion < LockFile.CURRENT_VERSION) {
            throw new CorruptLock(path, "锁文件版本 v" + declaredVersion + " 过旧，本实现只支持 v"
                    + LockFile.CURRENT_VERSION);
        }

        // 2) Digest line must be the last line and must verify over the exact prefix.
        Matcher digestMatcher = DIGEST_LINE.matcher(text);
        if (!digestMatcher.find()) {
            throw new CorruptLock(path, "缺少末行 '# digest <sha256>' 或末行格式不是 64 位十六进制摘要");
        }
        String tail = text.substring(digestMatcher.end());
        if (!tail.isEmpty() && !tail.equals("\n") && !tail.equals("\r\n") && !tail.equals("\r")) {
            throw new CorruptLock(path, "# digest 行之后存在多余内容，末行必须是 digest 行");
        }
        byte[] prefix = text.substring(0, digestMatcher.start()).getBytes(StandardCharsets.UTF_8);
        String actualDigest = Digests.sha256Hex(prefix);
        String recordedDigest = digestMatcher.group(1).toLowerCase(Locale.ROOT);
        if (!actualDigest.equals(recordedDigest)) {
            throw new CorruptLock(path, "末行摘要不符: 记录 " + recordedDigest
                    + "，按文件前缀重新计算 " + actualDigest);
        }

        // 3) Entry rows between header and digest line.
        String body = text.substring(0, digestMatcher.start());
        List<String> bodyLines = splitLines(body);
        // bodyLines[0] is the header; every subsequent line is an entry (the body ends
        // with a newline, so splitLines does not produce a trailing empty element).
        List<LockEntry> entries = new ArrayList<>();
        Set<Coordinate> seen = new HashSet<>();
        for (int i = 1; i < bodyLines.size(); i++) {
            String line = bodyLines.get(i);
            if (line.isBlank()) {
                throw new CorruptLock(path, "第 " + (i + 1) + " 行为空；锁文件不允许空行");
            }
            Matcher em = ENTRY_LINE.matcher(line);
            if (!em.matches()) {
                throw new CorruptLock(path, "锁行格式错误（应为 组:名称:版本 sha256=<64hex>）: "
                        + abbrev(line));
            }
            Coordinate coordinate;
            try {
                coordinate = new Coordinate(em.group(1), em.group(2));
            } catch (IllegalArgumentException e) {
                throw new CorruptLock(path, "锁行坐标非法: " + abbrev(line) + "（" + e.getMessage() + "）");
            }
            String versionRaw = em.group(3);
            String hash = em.group(4).toLowerCase(Locale.ROOT);
            LockEntry entry;
            try {
                entry = new LockEntry(coordinate, versionRaw, hash);
            } catch (RuntimeException e) {
                throw new CorruptLock(path, "锁行版本或摘要非法: " + abbrev(line) + "（" + e.getMessage() + "）");
            }
            if (!seen.add(coordinate)) {
                throw new CorruptLock(path, "锁文件中坐标重复: " + coordinate.key());
            }
            entries.add(entry);
        }

        return LockFile.parsed(declaredVersion, entries, recordedDigest);
    }

    /**
     * Atomically writes {@code lock} to {@code target}: temp file in the same directory,
     * then atomic rename (falling back to a plain replace move). On any failure the temp
     * file is removed and the existing target is preserved.
     */
    public static void writeAtomic(Path target, LockFile lock) {
        Path absolute = target.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        Path tmp = null;
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tmp = Files.createTempFile(parent, ".depres-lock-", ".tmp");
            byte[] bytes = lock.renderBytes();
            Files.write(tmp, bytes, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.CREATE);
            try {
                Files.move(tmp, absolute,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException | UnsupportedOperationException e) {
                Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // Best-effort cleanup; the original write failure is what matters.
                }
            }
            throw new LockWriteException(absolute, e);
        }
    }

    /** Builds a lock from a result and writes it atomically. */
    public static void writeFromResult(Path target, com.example.depres.resolve.ResolveResult result) {
        writeAtomic(target, LockFile.fromResult(result));
    }

    private static String firstLine(String text) {
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        if (first.endsWith("\r")) {
            first = first.substring(0, first.length() - 1);
        }
        return first;
    }

    /** Splits on {@code \n}, stripping a trailing {@code \r} and ignoring a single trailing empty. */
    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            if (text.charAt(i) == '\n') {
                String line = text.substring(start, i);
                if (line.endsWith("\r")) {
                    line = line.substring(0, line.length() - 1);
                }
                lines.add(line);
                start = i + 1;
            }
        }
        if (start < n) {
            String line = text.substring(start);
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            lines.add(line);
        } else if (lines.isEmpty()) {
            lines.add("");
        }
        return lines;
    }

    private static String abbrev(String s) {
        if (s == null) {
            return "<null>";
        }
        return s.length() <= 80 ? s : s.substring(0, 77) + "...";
    }
}
