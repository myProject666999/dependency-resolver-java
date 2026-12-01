package com.example.depres.support;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Descriptor;
import com.example.depres.repo.Repository;

/**
 * Test decorator recording every {@link Repository#readDescriptor} call as
 * {@code group:name:version} tokens, in call order. Used to assert that losing subtrees
 * never trigger descriptor reads (the specification's call-set guarantees).
 *
 * <p>Also supports configurable failures for list/read operations and an optional
 * version-list reordering strategy.
 */
public final class RecordingRepository implements Repository {

    public record ReadCall(String coordinateKey, String version) {
        public String token() {
            return coordinateKey + ":" + version;
        }
    }

    private final Repository delegate;
    private final List<ReadCall> readCalls = Collections.synchronizedList(new ArrayList<>());
    private final List<String> listCalls = Collections.synchronizedList(new ArrayList<>());

    /** If non-null, {@code listVersions} throws this for every coordinate. */
    private volatile RuntimeException listFailure;
    /** If non-null, {@code readDescriptor} throws this when the coordinate matches. */
    private volatile Coordinate readFailureCoordinate;
    private volatile String readFailureVersion;
    private volatile RuntimeException readFailure;
    private volatile boolean reverseVersions;

    public RecordingRepository(Repository delegate) {
        this.delegate = delegate;
    }

    public RecordingRepository withReversedVersionLists() {
        this.reverseVersions = true;
        return this;
    }

    public RecordingRepository failListWith(RuntimeException failure) {
        this.listFailure = failure;
        return this;
    }

    public RecordingRepository failReadFor(Coordinate coordinate, String version, RuntimeException failure) {
        this.readFailureCoordinate = coordinate;
        this.readFailureVersion = version;
        this.readFailure = failure;
        return this;
    }

    public List<ReadCall> readCalls() {
        synchronized (readCalls) {
            return new ArrayList<>(readCalls);
        }
    }

    public List<String> readTokens() {
        return readCalls().stream().map(ReadCall::token).toList();
    }

    public List<String> listCallCoordinates() {
        synchronized (listCalls) {
            return new ArrayList<>(listCalls);
        }
    }

    @Override
    public List<String> listVersions(Coordinate coordinate) {
        listCalls.add(coordinate.key());
        if (listFailure != null) {
            throw listFailure;
        }
        List<String> versions = new ArrayList<>(delegate.listVersions(coordinate));
        if (reverseVersions) {
            Collections.reverse(versions);
        }
        return versions;
    }

    @Override
    public Descriptor readDescriptor(Coordinate coordinate, String version) {
        readCalls.add(new ReadCall(coordinate.key(), version));
        if (readFailure != null && readFailureCoordinate.equals(coordinate)
                && (readFailureVersion == null || readFailureVersion.equals(version))) {
            throw readFailure;
        }
        return delegate.readDescriptor(coordinate, version);
    }
}
