package com.example.depres.resolve;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import com.example.depres.lock.LockFile;
import com.example.depres.lock.LockIO;
import com.example.depres.model.Dependency;
import com.example.depres.repo.Repository;

/**
 * The public entry point of the dependency resolver.
 *
 * <p>A {@code Resolver} is a stateless, thread-safe facade: all per-resolution state lives
 * in a fresh {@link ResolutionEngine} and the only instance field is the immutable
 * {@link ResolveOptions}. The same instance may therefore be used concurrently by multiple
 * threads; identical inputs always produce identical {@link ResolveResult}s (and identical
 * canonical strings).
 *
 * <p>Typical usage:
 * <pre>{@code
 * Repository repo = new InMemoryRepository()...;
 * Resolver resolver = new Resolver();                 // conflict policy = FAIL
 * ResolveResult result = resolver.resolve(rootDependencies, repo);
 * LockIO.writeFromResult(lockPath, result);            // atomic lock write
 *
 * // Later, with the lock present:
 * ResolveResult locked = resolver.resolveLocked(rootDependencies, repo, lockPath);
 * }</pre>
 */
public final class Resolver {

    private final ResolveOptions options;

    public Resolver() {
        this(ResolveOptions.defaults());
    }

    public Resolver(ResolveOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    public ResolveOptions options() {
        return options;
    }

    /**
     * Unlocked resolution with the default (or configured) conflict policy.
     *
     * @param rootDependencies the root's direct dependencies in declaration order
     * @param repository      the version/descriptor repository (in-memory fakes in tests)
     */
    public ResolveResult resolve(List<Dependency> rootDependencies, Repository repository) {
        Objects.requireNonNull(rootDependencies, "rootDependencies");
        Objects.requireNonNull(repository, "repository");
        return new ResolutionEngine(repository, options, null).run(List.copyOf(rootDependencies));
    }

    /**
     * Locked resolution from an already parsed {@link LockFile}. Lock-pinned versions take
     * precedence over interval selection; all hard ranges are still enforced (violations
     * and coordinate-set drift raise {@link com.example.depres.error.LockStale}); descriptor
     * checksums are verified (mismatch raises {@link com.example.depres.error.ChecksumMismatch}).
     */
    public ResolveResult resolveLocked(List<Dependency> rootDependencies, Repository repository,
                                       LockFile lock) {
        Objects.requireNonNull(rootDependencies, "rootDependencies");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(lock, "lock");
        return new ResolutionEngine(repository, options, lock).run(List.copyOf(rootDependencies));
    }

    /**
     * Locked resolution reading and fully validating the lock file at {@code lockPath}
     * first (header version, digest, rows).
     */
    public ResolveResult resolveLocked(List<Dependency> rootDependencies, Repository repository,
                                       Path lockPath) {
        Objects.requireNonNull(lockPath, "lockPath");
        LockFile lock = LockIO.read(lockPath);
        return resolveLocked(rootDependencies, repository, lock);
    }

    /** Builds the canonical v1 lock for a successful result (in memory). */
    public LockFile lockFor(ResolveResult result) {
        return LockFile.fromResult(result);
    }

    /** Writes the lock for a successful result atomically (temp file + rename). */
    public void writeLock(Path lockPath, ResolveResult result) {
        LockIO.writeFromResult(lockPath, result);
    }
}
