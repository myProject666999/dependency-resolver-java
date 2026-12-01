package com.example.depres.resolve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.depres.error.VersionConflict;
import com.example.depres.model.Coordinate;
import com.example.depres.model.Dependency;
import com.example.depres.model.Exclusion;
import com.example.depres.repo.InMemoryRepository;
import com.example.depres.support.RecordingRepository;

/**
 * The six acceptance scenarios from the task statement, plus the exact descriptor-read
 * call sets that prove losing subtrees are never fetched.
 */
class AcceptanceScenariosTest {

    private static final Coordinate A = Coordinate.of("g", "A");
    private static final Coordinate B = Coordinate.of("g", "B");
    private static final Coordinate C = Coordinate.of("g", "C");
    private static final Coordinate D = Coordinate.of("g", "D");
    private static final Coordinate E = Coordinate.of("g", "E");
    private static final Coordinate F = Coordinate.of("g", "F");
    private static final Coordinate G = Coordinate.of("g", "G");
    private static final Coordinate X = Coordinate.of("g", "X");

    private final Resolver resolver = new Resolver();

    /** Scenario 1 + the exact golden lock inputs: A->C:1.0, B->C:2.0, A first wins C at depth 2. */
    @Test
    void scenario1_nearestWins_tieGoesToEarlierDeclaration() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "1.0"));
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "C", "2.0"));
        repo.publishStandard("g", "C", "1.0");
        repo.publishStandard("g", "C", "2.0");

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "1.0"),
                Dependency.of("g", "B", "1.0"));

        ResolveResult result = resolver.resolve(roots, repo);

        assertEquals(List.of("g:A:1.0", "g:B:1.0", "g:C:1.0"),
                result.nodes().stream().map(n -> n.coordinate().key() + ":" + n.selectedVersion().raw()).toList());

        ResolvedNode c = result.node(C);
        assertEquals("1.0", c.selectedVersion().raw());
        assertEquals(2, c.depth());
        assertEquals("root -> g:A:1.0 -> g:C:1.0", c.path().render());
        assertEquals(1, result.node(A).depth());
        assertEquals("root -> g:A:1.0", result.node(A).path().render());
        assertEquals("root -> g:B:1.0", result.node(B).path().render());

        // The losing C:2.0 descriptor must never be read.
        RecordingRepository recording = new RecordingRepository(repo);
        resolver.resolve(roots, recording);
        assertTrue(recording.readTokens().contains("g:C:1.0"));
        assertFalse(recording.readTokens().contains("g:C:2.0"),
                "落选请求 C:2.0 的描述不得被读取");
    }

    /** Scenario 2: exclusion g:C on the root->A edge removes C from A's subtree; B's C:2.0 wins. */
    @Test
    void scenario2_pathScopedExclusionReroutesCToB() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "1.0"));
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "C", "2.0"));
        repo.publishStandard("g", "C", "1.0");
        repo.publishStandard("g", "C", "2.0");

        Dependency aWithExclusion = new Dependency(A, "1.0", List.of(Exclusion.parse("g:C")));
        List<Dependency> roots = List.of(aWithExclusion, Dependency.of(B, "1.0", List.of()));

        RecordingRepository recording = new RecordingRepository(repo);
        ResolveResult result = resolver.resolve(roots, recording);

        assertEquals(List.of("g:A:1.0", "g:B:1.0", "g:C:2.0"),
                result.nodes().stream().map(n -> n.coordinate().key() + ":" + n.selectedVersion().raw()).toList());
        ResolvedNode c = result.node(C);
        assertEquals("2.0", c.selectedVersion().raw());
        assertEquals(2, c.depth());
        assertEquals("root -> g:B:1.0 -> g:C:2.0", c.path().render());

        List<String> reads = recording.readTokens();
        assertFalse(reads.contains("g:C:1.0"), "被排除的 C:1.0 请求不应产生读取");
        assertTrue(reads.contains("g:C:2.0"));
        assertTrue(reads.contains("g:A:1.0"));
        assertTrue(reads.contains("g:B:1.0"));
    }

    /** Scenario 3: A->B->C:3.0 (depth 3) vs D->C:1.0 (depth 2); shallower C via D wins. */
    @Test
    void scenario3_shallowerPathWinsEvenWhenOtherChainIsLonger() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "B", "1.0"));
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "C", "3.0"));
        repo.publishStandard("g", "D", "1.0", Dependency.of("g", "C", "1.0"));
        repo.publishStandard("g", "C", "1.0");
        repo.publishStandard("g", "C", "3.0");

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "1.0"),
                Dependency.of("g", "D", "1.0"));

        RecordingRepository recording = new RecordingRepository(repo);
        ResolveResult result = resolver.resolve(roots, recording);

        assertEquals("1.0", result.node(C).selectedVersion().raw());
        assertEquals(2, result.node(C).depth());
        assertEquals("root -> g:D:1.0 -> g:C:1.0", result.node(C).path().render());
        assertEquals("root -> g:A:1.0 -> g:B:1.0", result.node(Coordinate.of("g", "B")).path().render());

        List<String> reads = recording.readTokens();
        assertEquals(List.of("g:A:1.0", "g:D:1.0", "g:B:1.0", "g:C:1.0"), reads,
                "B 下的 C:3.0 落选，其描述不得读取；读取顺序即 BFS 展开顺序");
        assertFalse(reads.contains("g:C:3.0"));
    }

    /** Scenario 4: F wins at depth 2 via A with 1.0; X->F:2.0 loses; F:2.0 and G never read. */
    @Test
    void scenario4_loserSubtreeIsEntirelyDiscardedAndReadSetIsExact() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "F", "1.0"));
        repo.publishStandard("g", "E", "1.0", Dependency.of("g", "X", "1.0"));
        repo.publishStandard("g", "F", "1.0"); // F:1.0 has no dependencies
        repo.publishStandard("g", "X", "1.0", Dependency.of("g", "F", "2.0"));
        repo.publishStandard("g", "F", "2.0", Dependency.of("g", "G", "1.0"));
        repo.publishStandard("g", "G", "1.0");

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "1.0"),
                Dependency.of("g", "E", "1.0"));

        RecordingRepository recording = new RecordingRepository(repo);
        ResolveResult result = resolver.resolve(roots, recording);

        assertEquals(List.of("g:A:1.0", "g:E:1.0", "g:F:1.0", "g:X:1.0"),
                result.nodes().stream().map(n -> n.coordinate().key() + ":" + n.selectedVersion().raw()).toList());
        assertFalse(result.contains(G));
        assertEquals("1.0", result.node(F).selectedVersion().raw());
        assertEquals(2, result.node(F).depth());
        assertEquals("root -> g:A:1.0 -> g:F:1.0", result.node(F).path().render());

        assertEquals(List.of("g:A:1.0", "g:E:1.0", "g:F:1.0", "g:X:1.0"),
                recording.readTokens(),
                "仓库被读取描述的坐标必须恰为 A:1.0、E:1.0、F:1.0、X:1.0");
        assertFalse(recording.readTokens().contains("g:F:2.0"));
        assertFalse(recording.readTokens().contains("g:G:1.0"));
    }

    /** Scenario 5: hard range [1.0,2.0) over five versions selects 2.0-rc1 (pre-release inside). */
    @Test
    void scenario5_hardRangePicksHighestContainedIncludingPreReleaseOfUpper() {
        InMemoryRepository repo = new InMemoryRepository();
        for (String version : List.of("1.0", "1.5", "2.0-rc1", "2.0", "2.1")) {
            repo.publishStandard("g", "C", version);
        }
        List<Dependency> roots = List.of(Dependency.of("g", "C", "[1.0,2.0)"));

        ResolveResult result = resolver.resolve(roots, repo);
        assertEquals("2.0-rc1", result.node(C).selectedVersion().raw());
        assertEquals(1, result.node(C).depth());
        assertEquals("root -> g:C:[1.0,2.0)", result.node(C).path().render());

        // Order independence: the repository returning versions in reverse must not change it.
        InMemoryRepository reversedRepo = new InMemoryRepository(InMemoryRepository.VersionOrder.REVERSED);
        for (String version : List.of("1.0", "1.5", "2.0-rc1", "2.0", "2.1")) {
            reversedRepo.publishStandard("g", "C", version);
        }
        ResolveResult reversedResult = resolver.resolve(roots, reversedRepo);
        assertEquals(result.toCanonicalString(), reversedResult.toCanonicalString());
        assertEquals("2.0-rc1", reversedResult.node(C).selectedVersion().raw());
    }

    /** Scenario 6: A:[1.0] wins at depth 1; B keeps A:[2.0] as a retained losing request -> VersionConflict. */
    @Test
    void scenario6_conflictNamesSelectedVersionRangeAndBothPaths() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0");
        repo.publishStandard("g", "A", "2.0");
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "A", "[2.0]"));

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "[1.0]"),
                Dependency.of("g", "B", "1.0"));

        VersionConflict conflict = assertThrows(VersionConflict.class,
                () -> resolver.resolve(roots, repo));

        assertEquals(A, conflict.coordinate());
        assertEquals("1.0", conflict.selected().raw());
        assertEquals("[2.0]", conflict.violatedRange().raw());
        assertEquals("root -> g:A:[1.0]", conflict.winningPath().render());
        assertEquals("root -> g:B:1.0 -> g:A:[2.0]", conflict.violatingPath().render());

        String message = conflict.getMessage();
        assertTrue(message.contains("1.0"));
        assertTrue(message.contains("[2.0]"));
        assertTrue(message.contains("root -> g:A:[1.0]"));
        assertTrue(message.contains("root -> g:B:1.0 -> g:A:[2.0]"));
    }

    /** In WARN policy the same graph resolves and the violation is a structured warning. */
    @Test
    void conflictPolicyWarnReturnsResultWithWarningInsteadOfThrowing() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0");
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "A", "[2.0]"));

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "[1.0]"),
                Dependency.of("g", "B", "1.0"));

        Resolver warnResolver = new Resolver(ResolveOptions.of(ConflictPolicy.WARN));
        ResolveResult result = warnResolver.resolve(roots, repo);

        assertEquals(List.of("g:A:1.0", "g:B:1.0"),
                result.nodes().stream().map(n -> n.coordinate().key() + ":" + n.selectedVersion().raw()).toList());
        assertEquals(1, result.warnings().size());
        ResolutionWarning warning = result.warnings().get(0);
        assertEquals("1.0", warning.selected().raw());
        assertEquals("[2.0]", warning.violatedRange().raw());
        assertEquals("root -> g:A:[1.0]", warning.winningPath().render());
        assertEquals("root -> g:B:1.0 -> g:A:[2.0]", warning.violatingPath().render());
        assertTrue(warning.message().contains("版本冲突"));
    }

    /** A dependency cycle terminates: the second encounter of the already-won coordinate is a loser. */
    @Test
    void cycleTerminatesAndSecondEncounterLoses() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "B", "1.0"));
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "A", "1.0"));

        ResolveResult result = resolver.resolve(List.of(Dependency.of("g", "A", "1.0")), repo);
        assertEquals(List.of("g:A:1.0", "g:B:1.0"),
                result.nodes().stream().map(n -> n.coordinate().key() + ":" + n.selectedVersion().raw()).toList());
        assertEquals(2, result.nodes().size());
    }

    /** Root declaring the same coordinate twice at depth 1: first declaration wins; the second hard range is checked. */
    @Test
    void duplicateRootCoordinate_firstDeclarationWinsAndSecondHardRangeChecked() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0");

        List<Dependency> roots = List.of(
                Dependency.of("g", "A", "1.0"),
                Dependency.of("g", "A", "[2.0]"));

        VersionConflict conflict = assertThrows(VersionConflict.class,
                () -> resolver.resolve(roots, repo));
        assertEquals("1.0", conflict.selected().raw());
        assertEquals("[2.0]", conflict.violatedRange().raw());
        assertEquals("root -> g:A:1.0", conflict.winningPath().render());
        assertEquals("root -> g:A:[2.0]", conflict.violatingPath().render());
    }
}
