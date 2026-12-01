package com.example.depres.resolve;

import java.util.Objects;

/**
 * Immutable resolver configuration. Instances are thread-safe and shareable; a single
 * {@link Resolver} configured with one options object may be used concurrently.
 */
public final class ResolveOptions {

    private final ConflictPolicy conflictPolicy;

    private ResolveOptions(ConflictPolicy conflictPolicy) {
        this.conflictPolicy = Objects.requireNonNull(conflictPolicy, "conflictPolicy");
    }

    public static ResolveOptions defaults() {
        return new ResolveOptions(ConflictPolicy.FAIL);
    }

    public static ResolveOptions of(ConflictPolicy conflictPolicy) {
        return new ResolveOptions(conflictPolicy);
    }

    public ConflictPolicy conflictPolicy() {
        return conflictPolicy;
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public static Builder builder() {
        return new Builder(defaults());
    }

    /** Fluent builder for {@link ResolveOptions}. */
    public static final class Builder {
        private ConflictPolicy conflictPolicy;

        private Builder(ResolveOptions base) {
            this.conflictPolicy = base.conflictPolicy;
        }

        public Builder conflictPolicy(ConflictPolicy policy) {
            this.conflictPolicy = Objects.requireNonNull(policy);
            return this;
        }

        public ResolveOptions build() {
            return new ResolveOptions(conflictPolicy);
        }
    }
}
