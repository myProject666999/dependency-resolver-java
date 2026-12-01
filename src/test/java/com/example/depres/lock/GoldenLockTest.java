package com.example.depres.lock;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.example.depres.model.Dependency;
import com.example.depres.resolve.ResolveResult;
import com.example.depres.resolve.Resolver;
import com.example.depres.repo.InMemoryRepository;

/**
 * The exact lock-file vectors given in the task for acceptance scenario 1: three coordinate
 * rows with the prescribed SHA-256 values and the prescribed final digest.
 */
class GoldenLockTest {

    static final String GOLDEN_LOCK = """
            # depres-lock v1
            g:A:1.0 sha256=a946ece92940357bc285ab460d3957bf4dd0c5429432d1ea36c7ec0f4f4b437c
            g:B:1.0 sha256=f94f1770ff3c353af57a883b38768046b9feb4dfddf346d8b49f7eba0e4d84a3
            g:C:1.0 sha256=713c7ec64e15e0caa48587ee972ca277d274ce8d48d2d1266c73f13f39e06312
            # digest 438aea4edaed676a28649ff742ca19e9037c70c3f883e115c0ca5e2e62d35aa1
            """;

    static InMemoryRepository goldenRepository() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "1.0"));
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "C", "2.0"));
        repo.publishStandard("g", "C", "1.0");
        repo.publishStandard("g", "C", "2.0");
        return repo;
    }

    static List<Dependency> goldenRoots() {
        return List.of(
                Dependency.of("g", "A", "1.0"),
                Dependency.of("g", "B", "1.0"));
    }

    @Test
    void descriptorByteConventionMatchesPrescribedHashes() {
        assertEquals("a946ece92940357bc285ab460d3957bf4dd0c5429432d1ea36c7ec0f4f4b437c",
                com.example.depres.util.Digests.sha256Hex(
                        InMemoryRepository.standardDescriptorBytes(
                                com.example.depres.model.Coordinate.of("g", "A"), "1.0")));
        assertEquals("713c7ec64e15e0caa48587ee972ca277d274ce8d48d2d1266c73f13f39e06312",
                com.example.depres.util.Digests.sha256Hex(
                        InMemoryRepository.standardDescriptorBytes(
                                com.example.depres.model.Coordinate.of("g", "C"), "1.0")));
    }

    @Test
    void generatedLockIsByteForByteThePrescribedGoldenFile(@TempDir Path tempDir) throws Exception {
        Resolver resolver = new Resolver();
        ResolveResult result = resolver.resolve(goldenRoots(), goldenRepository());

        LockFile lock = resolver.lockFor(result);
        assertEquals(GOLDEN_LOCK, lock.render(), "锁文件文本必须与题目给出的黄金向量逐字一致");

        Path lockPath = tempDir.resolve("depres-lock.txt");
        resolver.writeLock(lockPath, result);

        byte[] onDisk = Files.readAllBytes(lockPath);
        assertArrayEquals(GOLDEN_LOCK.getBytes(StandardCharsets.UTF_8), onDisk);

        // The written file must parse and verify its own digest.
        LockFile parsed = assertDoesNotThrow(() -> LockIO.read(lockPath));
        assertEquals("438aea4edaed676a28649ff742ca19e9037c70c3f883e115c0ca5e2e62d35aa1",
                parsed.digest());
        assertEquals(3, parsed.entries().size());
        assertEquals("a946ece92940357bc285ab460d3957bf4dd0c5429432d1ea36c7ec0f4f4b437c",
                parsed.entry(com.example.depres.model.Coordinate.of("g", "A")).sha256());
    }

    @Test
    void goldenLockTextParsesAndDigestVerifies(@TempDir Path tempDir) throws Exception {
        Path lockPath = tempDir.resolve("golden.lock");
        Files.writeString(lockPath, GOLDEN_LOCK, StandardCharsets.UTF_8);
        LockFile lock = LockIO.read(lockPath);
        assertEquals(3, lock.entries().size());
        assertEquals("g:C:1.0",
                lock.entries().get(2).coordinate().key() + ":" + lock.entries().get(2).versionRaw());
        assertTrue(lock.contains(com.example.depres.model.Coordinate.of("g", "B")));
    }

    @Test
    void lockedResolutionWithFreshLockEqualsUnlockedCanonicalString(@TempDir Path tempDir) {
        Resolver resolver = new Resolver();
        InMemoryRepository repo = goldenRepository();
        List<Dependency> roots = goldenRoots();

        ResolveResult unlocked = resolver.resolve(roots, repo);
        Path lockPath = tempDir.resolve("depres-lock.txt");
        resolver.writeLock(lockPath, unlocked);

        ResolveResult lockedFromPath = resolver.resolveLocked(roots, repo, lockPath);
        assertEquals(unlocked.toCanonicalString(), lockedFromPath.toCanonicalString());
        assertEquals(unlocked, lockedFromPath, "新鲜锁前提下带锁与不带锁结果必须相同");

        LockFile lock = LockIO.read(lockPath);
        ResolveResult lockedFromObject = resolver.resolveLocked(roots, repo, lock);
        assertEquals(unlocked.toCanonicalString(), lockedFromObject.toCanonicalString());
    }
}
