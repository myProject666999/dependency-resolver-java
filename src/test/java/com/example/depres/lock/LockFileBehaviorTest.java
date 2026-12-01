package com.example.depres.lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.example.depres.error.ChecksumMismatch;
import com.example.depres.error.CorruptLock;
import com.example.depres.error.LockStale;
import com.example.depres.error.LockWriteException;
import com.example.depres.error.UnsupportedLockVersion;
import com.example.depres.model.Coordinate;
import com.example.depres.model.Dependency;
import com.example.depres.resolve.ResolveResult;
import com.example.depres.resolve.ResolvedNode;
import com.example.depres.resolve.Resolver;
import com.example.depres.repo.InMemoryRepository;
import com.example.depres.util.Digests;

class LockFileBehaviorTest {

    private final Resolver resolver = new Resolver();

    private Path writeText(Path dir, String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.writeString(p, text, StandardCharsets.UTF_8);
        return p;
    }

    private String digestOfPrefix(String body) {
        return Digests.sha256Hex(body.getBytes(StandardCharsets.UTF_8));
    }

    // ---- structural validation -------------------------------------------------

    @Test
    void higherHeaderVersionReportsUnsupportedLockVersion(@TempDir Path dir) throws Exception {
        String content = "# depres-lock v2\n"
                + "g:A:1.0 sha256=" + "0".repeat(64) + "\n"
                + "# digest " + "a".repeat(64) + "\n";
        Path p = writeText(dir, "v2.lock", content);
        UnsupportedLockVersion ex = assertThrows(UnsupportedLockVersion.class, () -> LockIO.read(p));
        assertEquals(2, ex.foundVersion());
        assertEquals(1, ex.supportedVersion());
    }

    @Test
    void missingDigestLineReportsCorruptLock(@TempDir Path dir) throws Exception {
        String content = "# depres-lock v1\n"
                + "g:A:1.0 sha256=" + "a".repeat(64) + "\n";
        Path p = writeText(dir, "no-digest.lock", content);
        assertThrows(CorruptLock.class, () -> LockIO.read(p));
    }

    @Test
    void malformedDigestLineReportsCorruptLock(@TempDir Path dir) throws Exception {
        String content = "# depres-lock v1\n"
                + "g:A:1.0 sha256=" + "a".repeat(64) + "\n"
                + "# digest not-a-hash\n";
        Path p = writeText(dir, "bad-digest.lock", content);
        assertThrows(CorruptLock.class, () -> LockIO.read(p));
    }

    @Test
    void tamperedRowBreaksDigestAndReportsCorruptLock(@TempDir Path dir) throws Exception {
        // A structurally valid lock whose row hash was changed without recomputing digest.
        String body = "# depres-lock v1\n"
                + "g:A:1.0 sha256=" + "a".repeat(64) + "\n";
        String digest = digestOfPrefix(body);
        String tampered = "# depres-lock v1\n"
                + "g:A:1.0 sha256=" + "b".repeat(64) + "\n"
                + "# digest " + digest + "\n";
        Path p = writeText(dir, "tampered.lock", tampered);
        CorruptLock ex = assertThrows(CorruptLock.class, () -> LockIO.read(p));
        assertTrue(ex.getMessage().contains("摘要不符"));
    }

    @Test
    void wrongDigestValueReportsCorruptLock(@TempDir Path dir) throws Exception {
        String body = "# depres-lock v1\n"
                + "g:A:1.0 sha256=" + "a".repeat(64) + "\n";
        String content = body + "# digest " + "f".repeat(64) + "\n";
        Path p = writeText(dir, "wrong-digest.lock", content);
        assertThrows(CorruptLock.class, () -> LockIO.read(p));
    }

    @Test
    void badHeaderReportsCorruptLock(@TempDir Path dir) throws Exception {
        Path p = writeText(dir, "bad-header.lock", "# some-other-format\n");
        assertThrows(CorruptLock.class, () -> LockIO.read(p));
    }

    @Test
    void malformedRowReportsCorruptLock(@TempDir Path dir) throws Exception {
        String body = "# depres-lock v1\n"
                + "not-a-valid-row\n";
        String content = body + "# digest " + digestOfPrefix(body) + "\n";
        Path p = writeText(dir, "bad-row.lock", content);
        assertThrows(CorruptLock.class, () -> LockIO.read(p));
    }

    @Test
    void trailingContentAfterDigestReportsCorruptLock(@TempDir Path dir) throws Exception {
        String body = "# depres-lock v1\n";
        String digest = digestOfPrefix(body);
        String content = body + "# digest " + digest + "\n" + "extra line\n";
        Path p = writeText(dir, "trailing.lock", content);
        assertThrows(CorruptLock.class, () -> LockIO.read(p));
    }

    // ---- LockStale -------------------------------------------------------------

    @Test
    void lockWithCoordinateAbsentFromGraphReportsLockStale(@TempDir Path dir) {
        InMemoryRepository repo = GoldenLockTest.goldenRepository();
        List<Dependency> roots = GoldenLockTest.goldenRoots();
        ResolveResult unlocked = resolver.resolve(roots, repo);

        // Build a lock containing only A and B (C missing) with correct checksums.
        List<LockEntry> entries = new ArrayList<>();
        for (ResolvedNode node : unlocked.nodes()) {
            if (!node.coordinate().equals(Coordinate.of("g", "C"))) {
                entries.add(new LockEntry(node.coordinate(), node.selectedVersion().raw(),
                        Digests.sha256Hex(node.descriptor().rawBytes())));
            }
        }
        Path lockPath = dir.resolve("partial.lock");
        LockIO.writeAtomic(lockPath, LockFile.create(entries));

        LockStale stale = assertThrows(LockStale.class,
                () -> resolver.resolveLocked(roots, repo, lockPath));
        assertTrue(stale.coordinatesInGraphButNotLocked().contains(Coordinate.of("g", "C")));
    }

    @Test
    void lockWithExtraCoordinateNotInGraphReportsLockStale(@TempDir Path dir) {
        InMemoryRepository repo = GoldenLockTest.goldenRepository();
        List<Dependency> roots = GoldenLockTest.goldenRoots();
        ResolveResult unlocked = resolver.resolve(roots, repo);

        List<LockEntry> entries = new ArrayList<>();
        for (ResolvedNode node : unlocked.nodes()) {
            entries.add(new LockEntry(node.coordinate(), node.selectedVersion().raw(),
                    Digests.sha256Hex(node.descriptor().rawBytes())));
        }
        // Extra coordinate that the current graph never produces; its checksum is never read.
        entries.add(new LockEntry(Coordinate.of("g", "Z"), "9.9", "c".repeat(64)));
        Path lockPath = dir.resolve("extra.lock");
        LockIO.writeAtomic(lockPath, LockFile.create(entries));

        LockStale stale = assertThrows(LockStale.class,
                () -> resolver.resolveLocked(roots, repo, lockPath));
        assertTrue(stale.coordinatesLockedButAbsent().contains(Coordinate.of("g", "Z")));
    }

    @Test
    void lockPinnedVersionViolatingHardRangeReportsLockStale(@TempDir Path dir) {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0");
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "A", "[2.0]"));

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "[1.0]"),
                Dependency.of("g", "B", "1.0"));

        // Hand-build a lock pinning A to 1.0 (its real descriptor bytes) and B to 1.0.
        String hashA = Digests.sha256Hex(InMemoryRepository.standardDescriptorBytes(
                Coordinate.of("g", "A"), "1.0"));
        String hashB = Digests.sha256Hex(InMemoryRepository.standardDescriptorBytes(
                Coordinate.of("g", "B"), "1.0"));
        LockFile lock = LockFile.create(List.of(
                new LockEntry(Coordinate.of("g", "A"), "1.0", hashA),
                new LockEntry(Coordinate.of("g", "B"), "1.0", hashB)));
        Path lockPath = dir.resolve("conflict.lock");
        LockIO.writeAtomic(lockPath, lock);

        LockStale stale = assertThrows(LockStale.class,
                () -> resolver.resolveLocked(roots, repo, lockPath));
        assertEquals(1, stale.constraintViolations().size());
        LockStale.ConstraintViolation v = stale.constraintViolations().get(0);
        assertEquals(Coordinate.of("g", "A"), v.coordinate());
        assertEquals("1.0", v.pinned().raw());
        assertEquals("[2.0]", v.range().raw());
        assertEquals("root -> g:B:1.0 -> g:A:[2.0]", v.violatingPath().render());
    }

    // ---- ChecksumMismatch ------------------------------------------------------

    @Test
    void changedDescriptorChecksumReportsChecksumMismatchAndDoesNotReResolve(@TempDir Path dir) {
        InMemoryRepository repo = GoldenLockTest.goldenRepository();
        List<Dependency> roots = GoldenLockTest.goldenRoots();
        Path lockPath = dir.resolve("golden.lock");
        resolver.writeLock(lockPath, resolver.resolve(roots, repo));

        // The repository now serves different raw bytes for g:C:1.0 (same dependency shape).
        repo.publish(Coordinate.of("g", "C"), "1.0",
                List.of(), "descriptor of g:C:1.0 - tampered content".getBytes(StandardCharsets.UTF_8));

        ChecksumMismatch mismatch = assertThrows(ChecksumMismatch.class,
                () -> resolver.resolveLocked(roots, repo, lockPath));
        assertEquals(Coordinate.of("g", "C"), mismatch.coordinate());
        assertEquals("1.0", mismatch.version().raw());
        assertEquals("713c7ec64e15e0caa48587ee972ca277d274ce8d48d2d1266c73f13f39e06312",
                mismatch.expectedSha256());
        assertEquals(Digests.sha256Hex("descriptor of g:C:1.0 - tampered content".getBytes(StandardCharsets.UTF_8)),
                mismatch.actualSha256());

        // Unlocked resolution against the changed repository still works (no silent fallback in lock mode).
        ResolveResult unlocked = resolver.resolve(roots, repo);
        assertEquals("1.0", unlocked.node(Coordinate.of("g", "C")).selectedVersion().raw());
    }

    // ---- Lock pin precedence over interval selection ---------------------------

    @Test
    void lockPinTakesPrecedenceOverRangeSelectionWhenItSatisfiesTheRange(@TempDir Path dir) {
        InMemoryRepository repo = new InMemoryRepository();
        for (String version : List.of("1.0", "1.5", "2.0-rc1", "2.0", "2.1")) {
            repo.publishStandard("g", "C", version);
        }
        List<Dependency> roots = List.of(Dependency.of("g", "C", "[1.0,2.0)"));

        // Unlocked would pick 2.0-rc1; the lock instead pins 1.5, which is inside the range.
        String hash15 = Digests.sha256Hex(InMemoryRepository.standardDescriptorBytes(
                Coordinate.of("g", "C"), "1.5"));
        LockFile lock = LockFile.create(List.of(
                new LockEntry(Coordinate.of("g", "C"), "1.5", hash15)));
        Path lockPath = dir.resolve("pin-15.lock");
        LockIO.writeAtomic(lockPath, lock);

        ResolveResult locked = resolver.resolveLocked(roots, repo, lockPath);
        assertEquals("1.5", locked.node(Coordinate.of("g", "C")).selectedVersion().raw(),
                "锁中固定版本优先于区间选择");
    }

    @Test
    void lockPinOutsideHardRangeReportsLockStaleEvenIfChecksumMatches(@TempDir Path dir) {
        InMemoryRepository repo = new InMemoryRepository();
        for (String version : List.of("1.0", "1.5", "2.0-rc1", "2.0", "2.1")) {
            repo.publishStandard("g", "C", version);
        }
        List<Dependency> roots = List.of(Dependency.of("g", "C", "[1.0,2.0)"));

        // Pin 2.0: checksum is valid, but [1.0,2.0) excludes the final 2.0.
        String hash20 = Digests.sha256Hex(InMemoryRepository.standardDescriptorBytes(
                Coordinate.of("g", "C"), "2.0"));
        LockFile lock = LockFile.create(List.of(
                new LockEntry(Coordinate.of("g", "C"), "2.0", hash20)));
        Path lockPath = dir.resolve("pin-20.lock");
        LockIO.writeAtomic(lockPath, lock);

        LockStale stale = assertThrows(LockStale.class,
                () -> resolver.resolveLocked(roots, repo, lockPath));
        assertEquals(1, stale.constraintViolations().size());
        assertEquals("[1.0,2.0)", stale.constraintViolations().get(0).range().raw());
    }

    // ---- atomic write failure preservation -------------------------------------

    @Test
    void failedAtomicWriteLeavesExistingLockUntouched(@TempDir Path dir) throws Exception {
        Path lockPath = dir.resolve("existing.lock");
        String oldContent = "# depres-lock v1\n# digest " + "0".repeat(64) + "\n";
        Files.writeString(lockPath, oldContent, StandardCharsets.UTF_8);

        // Make the directory non-writable so temp-file creation (and the rename) fails.
        assertTrue(dir.toFile().setWritable(false));
        try {
            LockFile lock = LockFile.create(List.of(
                    new LockEntry(Coordinate.of("g", "A"), "1.0", "a".repeat(64))));
            LockWriteException ex = assertThrows(LockWriteException.class,
                    () -> LockIO.writeAtomic(lockPath, lock));
            assertEquals(lockPath.toAbsolutePath().normalize(), ex.path().toAbsolutePath().normalize());

            assertEquals(oldContent, Files.readString(lockPath, StandardCharsets.UTF_8),
                    "写入失败时旧锁文件必须保持不变");
            try (var stream = Files.list(dir)) {
                List<String> leftovers = stream.map(p -> p.getFileName().toString())
                        .filter(n -> n.startsWith(".depres-lock-")).toList();
                assertTrue(leftovers.isEmpty(), "不得留下临时文件: " + leftovers);
            }
        } finally {
            // Restore permissions so JUnit can delete the temp directory.
            dir.toFile().setWritable(true);
        }
    }

    @Test
    void writeThenReadRoundTripPreservesGoldenFormat(@TempDir Path dir) {
        ResolveResult result = resolver.resolve(GoldenLockTest.goldenRoots(), GoldenLockTest.goldenRepository());
        Path lockPath = dir.resolve("roundtrip.lock");
        resolver.writeLock(lockPath, result);
        LockFile read = LockIO.read(lockPath);
        assertEquals(result.nodes().size(), read.entries().size());
        // Entries are sorted by coordinate byte order.
        List<String> keys = read.entries().stream().map(e -> e.coordinate().key()).toList();
        assertEquals(List.of("g:A", "g:B", "g:C"), keys);
        assertFalse(read.render().isEmpty());
    }
}
