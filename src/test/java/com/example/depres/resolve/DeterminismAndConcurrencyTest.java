package com.example.depres.resolve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.example.depres.model.Dependency;
import com.example.depres.repo.InMemoryRepository;

/**
 * Determinism and thread-safety: repeated resolutions are verbatim identical, version
 * listing order does not matter, and one shared {@link Resolver} instance used by many
 * threads returns the same result for the same input.
 */
class DeterminismAndConcurrencyTest {

    private List<Dependency> goldenRoots() {
        return GoldenScenarios.roots();
    }

    private InMemoryRepository goldenRepo() {
        return GoldenScenarios.repo();
    }

    @Test
    void repeatedResolutionsProduceVerbatimSameString() {
        Resolver resolver = new Resolver();
        List<Dependency> roots = goldenRoots();
        InMemoryRepository repo = goldenRepo();

        String first = resolver.resolve(roots, repo).toCanonicalString();
        for (int i = 0; i < 20; i++) {
            assertEquals(first, resolver.resolve(roots, repo).toCanonicalString());
        }
        // A fresh Resolver instance gives the same output too.
        assertEquals(first, new Resolver().resolve(roots, goldenRepo()).toCanonicalString());
    }

    @Test
    void outputIsIndependentOfRepositoryVersionListOrder() {
        List<Dependency> roots = List.of(Dependency.of("g", "C", "[1.0,2.0)"));
        List<String> versions = List.of("1.0", "1.5", "2.0-rc1", "2.0", "2.1");

        InMemoryRepository insertion = new InMemoryRepository(InMemoryRepository.VersionOrder.INSERTION);
        versions.forEach(v -> insertion.publishStandard("g", "C", v));

        InMemoryRepository reversed = new InMemoryRepository(InMemoryRepository.VersionOrder.REVERSED);
        versions.forEach(v -> reversed.publishStandard("g", "C", v));

        InMemoryRepository shuffled = new InMemoryRepository(InMemoryRepository.VersionOrder.UNSORTED);
        versions.forEach(v -> shuffled.publishStandard("g", "C", v));

        Resolver resolver = new Resolver();
        String base = resolver.resolve(roots, insertion).toCanonicalString();
        assertEquals(base, resolver.resolve(roots, reversed).toCanonicalString());
        assertEquals(base, resolver.resolve(roots, shuffled).toCanonicalString());
        assertEquals("g:C:2.0-rc1 depth=1 path=root -> g:C:[1.0,2.0)\n", base);
    }

    @Test
    void oneSharedResolverConcurrentSameInputYieldsIdenticalResults() throws InterruptedException {
        final Resolver resolver = new Resolver();
        final List<Dependency> roots = goldenRoots();
        // The repository itself is thread-safe (ConcurrentHashMap + synchronized version maps).
        final InMemoryRepository repo = goldenRepo();

        final String baseline = resolver.resolve(roots, repo).toCanonicalString();
        final int threads = 16;
        final int iterationsPerThread = 50;
        final Set<String> observed = ConcurrentHashMap.newKeySet();
        final Set<Throwable> failures = ConcurrentHashMap.newKeySet();
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int t = 0; t < threads; t++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        for (int i = 0; i < iterationsPerThread; i++) {
                            ResolveResult result = resolver.resolve(roots, repo);
                            observed.add(result.toCanonicalString());
                        }
                    } catch (Throwable ex) {
                        failures.add(ex);
                    }
                });
            }
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS), "并发任务超时");
        } finally {
            pool.shutdownNow();
        }
        assertTrue(failures.isEmpty(), "并发解析出现异常: " + failures);
        assertEquals(1, observed.size(), "所有线程必须得到逐字相同的结果，实际出现: " + observed);
        assertEquals(baseline, observed.iterator().next());
    }

    @Test
    void sharedWarnResolverConcurrentConflictInputStaysStable() throws InterruptedException {
        final Resolver warn = new Resolver(ResolveOptions.of(ConflictPolicy.WARN));
        final InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0");
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "A", "[2.0]"));
        final List<Dependency> roots = List.of(
                Dependency.of("g", "A", "[1.0]"),
                Dependency.of("g", "B", "1.0"));

        final String baseline = warn.resolve(roots, repo).toCanonicalString()
                + "|warnings=" + warn.resolve(roots, repo).warnings().size();

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        Set<String> observed = ConcurrentHashMap.newKeySet();
        List<Throwable> failures = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        for (int i = 0; i < 25; i++) {
                            ResolveResult r = warn.resolve(roots, repo);
                            observed.add(r.toCanonicalString() + "|warnings=" + r.warnings().size());
                        }
                    } catch (Throwable ex) {
                        synchronized (failures) {
                            failures.add(ex);
                        }
                    }
                });
            }
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        assertTrue(failures.isEmpty(), "WARN 并发异常: " + failures);
        assertEquals(Set.of(baseline), observed);
    }
}
