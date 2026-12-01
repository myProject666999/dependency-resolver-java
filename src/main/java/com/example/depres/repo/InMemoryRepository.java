package com.example.depres.repo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Dependency;
import com.example.depres.model.Descriptor;

/**
 * A thread-safe in-memory {@link Repository} used by the offline test suite (and usable as
 * a local fixture by embedders). No network access ever happens.
 *
 * <p>Descriptors are published per {@code coordinate + version}. The test-repository byte
 * convention from the specification is available via
 * {@link #standardDescriptorBytes(Coordinate, String)}: the UTF-8 bytes of
 * {@code "descriptor of <group>:<name>:<version>"}, e.g.
 * {@code descriptor of g:A:1.0}.
 *
 * <p>Version listing returns the versions in publication (insertion) order by default;
 * callers can request reversed or shuffled ordering through
 * {@link #withVersionOrder(VersionOrder)} to prove order independence.
 */
public final class InMemoryRepository implements Repository {

    /** How {@link #listVersions} presents stored versions. */
    public enum VersionOrder {
        /** Insertion/publication order. */
        INSERTION,
        /** Reversed insertion order (the spec's "仓库把版本倒序返回"). */
        REVERSED,
        /** Unsorted by version; the resolver must normalize anyway. */
        UNSORTED
    }

    private final Map<Coordinate, Map<String, Descriptor>> catalog = new ConcurrentHashMap<>();
    private volatile VersionOrder versionOrder = VersionOrder.INSERTION;
    /** Optional location label used only by tests/diagnostics; may carry credentials. */
    private volatile String location;

    public InMemoryRepository() {
    }

    public InMemoryRepository(VersionOrder versionOrder) {
        this.versionOrder = versionOrder;
    }

    /** Sets the version-list ordering strategy and returns {@code this} for chaining. */
    public InMemoryRepository withVersionOrder(VersionOrder order) {
        this.versionOrder = order == null ? VersionOrder.INSERTION : order;
        return this;
    }

    /**
     * Sets a repository location label (for example {@code https://user:pass@repo.example})
     * used by tests that verify credential redaction. The resolver never reads or logs
     * this label itself; failure messages from a stubbed repository may include it.
     */
    public InMemoryRepository withLocation(String location) {
        this.location = location;
        return this;
    }

    public String location() {
        return location;
    }

    /** The canonical descriptor raw bytes used by the task's test repository convention. */
    public static byte[] standardDescriptorBytes(Coordinate coordinate, String version) {
        return ("descriptor of " + coordinate.group() + ":" + coordinate.name() + ":" + version)
                .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Publishes a descriptor whose raw bytes follow the standard
     * {@code descriptor of g:X:V} convention and whose dependency list is given.
     */
    public InMemoryRepository publishStandard(String group, String name, String version,
                                               List<Dependency> dependencies) {
        Coordinate coordinate = Coordinate.of(group, name);
        byte[] bytes = standardDescriptorBytes(coordinate, version);
        return publish(coordinate, version, new Descriptor(dependencies, bytes));
    }

    /** Convenience overload with varargs dependencies. */
    public InMemoryRepository publishStandard(String group, String name, String version,
                                              Dependency... dependencies) {
        return publishStandard(group, name, version, List.of(dependencies));
    }

    /** Publishes an arbitrary descriptor (caller controls raw bytes). */
    public InMemoryRepository publish(Coordinate coordinate, String version, Descriptor descriptor) {
        Map<String, Descriptor> versions = catalog.computeIfAbsent(coordinate,
                k -> Collections.synchronizedMap(new LinkedHashMap<>()));
        versions.put(version, descriptor);
        return this;
    }

    /** Publishes a descriptor with explicit raw bytes and dependencies. */
    public InMemoryRepository publish(Coordinate coordinate, String version,
                                       List<Dependency> dependencies, byte[] rawBytes) {
        return publish(coordinate, version, new Descriptor(dependencies, rawBytes));
    }

    /** Returns the stored descriptor for inspection (may be {@code null}). */
    public Descriptor stored(Coordinate coordinate, String version) {
        Map<String, Descriptor> versions = catalog.get(coordinate);
        return versions == null ? null : versions.get(version);
    }

    /** Number of published versions for a coordinate. */
    public int versionCount(Coordinate coordinate) {
        Map<String, Descriptor> versions = catalog.get(coordinate);
        return versions == null ? 0 : versions.size();
    }

    @Override
    public List<String> listVersions(Coordinate coordinate) {
        Map<String, Descriptor> versions = catalog.get(coordinate);
        if (versions == null) {
            return List.of();
        }
        List<String> all;
        synchronized (versions) {
            all = new ArrayList<>(versions.keySet());
        }
        VersionOrder order = versionOrder;
        switch (order) {
            case REVERSED -> Collections.reverse(all);
            case UNSORTED -> Collections.shuffle(all, new java.util.Random(0xC0FFEE));
            case INSERTION -> {
                // already insertion order
            }
        }
        return List.copyOf(all);
    }

    @Override
    public Descriptor readDescriptor(Coordinate coordinate, String version) {
        Map<String, Descriptor> versions = catalog.get(coordinate);
        if (versions == null) {
            throw new RepositoryNotFoundException(coordinate, version, location);
        }
        Descriptor descriptor;
        synchronized (versions) {
            descriptor = versions.get(version);
        }
        if (descriptor == null) {
            throw new RepositoryNotFoundException(coordinate, version, location);
        }
        return descriptor;
    }

    /**
     * A repository failure used by the fake when a coordinate/version is unknown. It is a
     * {@link RuntimeException} carrying the optional location (credential-redacted) so
     * redaction behavior can be exercised end to end.
     */
    public static final class RepositoryNotFoundException extends RuntimeException {
        public RepositoryNotFoundException(Coordinate coordinate, String version, String location) {
            super("仓库 " + (location == null ? "<in-memory>"
                    : com.example.depres.util.SecretRedactor.redact(location))
                    + " 中找不到描述: " + coordinate.key() + ":" + version);
        }
    }

    /**
     * A {@link Repository} decorator that deliberately throws when a descriptor is read
     * for a configured coordinate/version (or always), used for failure-path tests.
     */
    public static final class ThrowingRepository implements Repository {
        private final Repository delegate;
        private final Coordinate failCoordinate;
        private final String failVersion;
        private final RuntimeException failure;

        public ThrowingRepository(Repository delegate, Coordinate failCoordinate, String failVersion,
                                   RuntimeException failure) {
            this.delegate = delegate;
            this.failCoordinate = failCoordinate;
            this.failVersion = failVersion;
            this.failure = failure;
        }

        @Override
        public List<String> listVersions(Coordinate coordinate) {
            return delegate.listVersions(coordinate);
        }

        @Override
        public Descriptor readDescriptor(Coordinate coordinate, String version) {
            if (failCoordinate.equals(coordinate)
                    && (failVersion == null || failVersion.equals(version))) {
                throw failure;
            }
            return delegate.readDescriptor(coordinate, version);
        }
    }

    /**
     * A {@link Repository} decorator that reverses (or shuffles) the version list returned
     * by the delegate while leaving descriptor reads untouched.
     */
    public static final class OrderShufflingRepository implements Repository {
        private final Repository delegate;
        private final boolean reverse;

        public OrderShufflingRepository(Repository delegate, boolean reverse) {
            this.delegate = delegate;
            this.reverse = reverse;
        }

        @Override
        public List<String> listVersions(Coordinate coordinate) {
            List<String> versions = new ArrayList<>(delegate.listVersions(coordinate));
            if (reverse) {
                Collections.reverse(versions);
            } else {
                Collections.shuffle(versions, new java.util.Random(12345));
            }
            return versions;
        }

        @Override
        public Descriptor readDescriptor(Coordinate coordinate, String version) {
            return delegate.readDescriptor(coordinate, version);
        }
    }
}
