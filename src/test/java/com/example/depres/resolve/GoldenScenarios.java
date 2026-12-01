package com.example.depres.resolve;

import java.util.List;

import com.example.depres.model.Dependency;
import com.example.depres.repo.InMemoryRepository;

/**
 * Shared fixture for the canonical acceptance scenario 1 (the one with the prescribed
 * golden lock hashes): root declares A:1.0 then B:1.0; A depends on C:1.0; B depends on
 * C:2.0; C:1.0 wins at depth 2 via the earlier declaration.
 */
final class GoldenScenarios {

    private GoldenScenarios() {
    }

    static List<Dependency> roots() {
        return List.of(
                Dependency.of("g", "A", "1.0"),
                Dependency.of("g", "B", "1.0"));
    }

    static InMemoryRepository repo() {
        InMemoryRepository repo = new InMemoryRepository();
        repo.publishStandard("g", "A", "1.0", Dependency.of("g", "C", "1.0"));
        repo.publishStandard("g", "B", "1.0", Dependency.of("g", "C", "2.0"));
        repo.publishStandard("g", "C", "1.0");
        repo.publishStandard("g", "C", "2.0");
        return repo;
    }
}
