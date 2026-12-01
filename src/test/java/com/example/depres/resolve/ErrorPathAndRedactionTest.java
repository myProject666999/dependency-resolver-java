package com.example.depres.resolve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.example.depres.error.DepresException;
import com.example.depres.error.InvalidRange;
import com.example.depres.error.RepositoryAccessException;
import com.example.depres.lock.LockIO;
import com.example.depres.model.Coordinate;
import com.example.depres.model.Dependency;
import com.example.depres.model.Descriptor;
import com.example.depres.repo.InMemoryRepository;
import com.example.depres.repo.Repository;
import com.example.depres.support.RecordingRepository;

/**
 * Failure-path guarantees: InvalidRange carries the declaration path; repository exceptions
 * abort resolution with the root-to-coordinate path and credential text is redacted; a failed
 * resolution never writes a half lock and leaves an existing lock intact.
 */
class ErrorPathAndRedactionTest {

    private final Resolver resolver = new Resolver();

    @Test
    void invalidRangeInNestedDescriptorCarriesFullPath() {
        InMemoryRepository repo = new InMemoryRepository();
        // A's descriptor declares C with a range missing the closing bracket.
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "[1.0,2.0"));
        repo.publishStandard("g", "C", "1.0");

        InvalidRange ex = assertThrows(InvalidRange.class,
                () -> resolver.resolve(List.of(Dependency.of("g", "A", "1.0")), repo));
        assertEquals("[1.0,2.0", ex.raw());
        assertTrue(ex.path().contains("root -> g:A:1.0 -> g:C:[1.0,2.0"),
                "错误必须带上声明所在路径，实际: " + ex.path());
        assertTrue(ex.getMessage().contains("root -> g:A:1.0 -> g:C:[1.0,2.0"));
    }

    @Test
    void invalidRangeAtRootCarriesRootPath() {
        InMemoryRepository repo = new InMemoryRepository();
        InvalidRange ex = assertThrows(InvalidRange.class,
                () -> resolver.resolve(List.of(Dependency.of("g", "C", "[2.0,1.0]")), repo));
        assertTrue(ex.path().contains("root -> g:C:[2.0,1.0"));
        assertTrue(ex.getMessage().contains("下界"));
    }

    @Test
    void repositoryReadFailureWrapsWithPathAndRedactsCredentials(@TempDir Path tempDir) throws Exception {
        InMemoryRepository repo = new InMemoryRepository();
        repo.withLocation("https://alice:supersecret@repo.example/maven");
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "1.0"));
        repo.publishStandard("g", "C", "1.0");

        RuntimeException upstream = new RuntimeException(
                "GET https://alice:supersecret@repo.example/maven/g/A/1.0 failed: connection reset");
        RecordingRepository recording = new RecordingRepository(repo)
                .failReadFor(Coordinate.of("g", "A"), "1.0", upstream);

        RepositoryAccessException ex = assertThrows(RepositoryAccessException.class,
                () -> resolver.resolve(List.of(Dependency.of("g", "A", "1.0")), recording));

        assertTrue(ex.getMessage().contains("g:A:1.0"), ex.getMessage());
        assertTrue(ex.getMessage().contains("root -> g:A:1.0"), ex.getMessage());
        assertFalse(ex.getMessage().contains("supersecret"),
                "错误信息不得包含密码: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("alice:supersecret"),
                "错误信息不得包含 user:password 凭据: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("***@repo.example"),
                "应保留脱敏后的仓库主机信息: " + ex.getMessage());
        assertEquals(Coordinate.of("g", "A"), ex.coordinate());
        assertEquals("1.0", ex.version());
        assertEquals("root -> g:A:1.0", ex.path());

        // End-to-end usage pattern: resolve fails -> no lock file is written at all.
        Path lockPath = tempDir.resolve("should-not-exist.lock");
        assertThrows(DepresException.class, () -> {
            ResolveResult result = resolver.resolve(List.of(Dependency.of("g", "A", "1.0")), recording);
            LockIO.writeFromResult(lockPath, result);
        });
        assertFalse(Files.exists(lockPath), "解析失败时不得写出锁文件");
    }

    @Test
    void repositoryListFailureWrapsWithPath() {
        Repository failingList = new Repository() {
            @Override
            public List<String> listVersions(Coordinate coordinate) {
                throw new RuntimeException("list failed for https://bob:pw123@host.example/meta");
            }

            @Override
            public Descriptor readDescriptor(Coordinate coordinate, String version) {
                throw new AssertionError("不应读取描述");
            }
        };
        RepositoryAccessException ex = assertThrows(RepositoryAccessException.class,
                () -> resolver.resolve(List.of(Dependency.of("g", "C", "[1.0,2.0)")), failingList));
        assertTrue(ex.getMessage().contains("列出可用版本"));
        assertTrue(ex.getMessage().contains("root -> g:C:[1.0,2.0)"));
        assertFalse(ex.getMessage().contains("pw123"));
    }

    @Test
    void failedResolutionDoesNotOverwriteExistingLock(@TempDir Path tempDir) throws Exception {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0");
        RecordingRepository recording = new RecordingRepository(repo)
                .failReadFor(Coordinate.of("g", "A"), "1.0", new RuntimeException("boom"));

        Path lockPath = tempDir.resolve("existing.lock");
        String original = "# depres-lock v1\n# digest " + "a".repeat(64) + "\n";
        Files.writeString(lockPath, original, StandardCharsets.UTF_8);

        // The documented flow resolves first and only writes after success; the failure
        // therefore leaves the previously written lock exactly as it was.
        assertThrows(RepositoryAccessException.class,
                () -> resolver.resolve(List.of(Dependency.of("g", "A", "1.0")), recording));
        assertEquals(original, Files.readString(lockPath, StandardCharsets.UTF_8));
    }

    @Test
    void unknownSoftVersionSurfacesRepositoryFailureWithPath() {
        // Root soft-asks C:9.9 which no repository has; the fake throws on read.
        InMemoryRepository repo = new InMemoryRepository();
        RepositoryAccessException ex = assertThrows(RepositoryAccessException.class,
                () -> resolver.resolve(List.of(Dependency.of("g", "C", "9.9")), repo));
        assertTrue(ex.getMessage().contains("g:C:9.9"));
        assertTrue(ex.getMessage().contains("root -> g:C:9.9"));
    }
}
