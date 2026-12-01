package com.example.depres.resolve;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;
import com.example.depres.model.VersionRange;

/**
 * A non-fatal hard-constraint violation recorded when the resolver runs with
 * {@link ConflictPolicy#WARN}. It carries exactly the information a
 * {@link com.example.depres.error.VersionConflict} would carry in {@code FAIL} mode.
 */
public record ResolutionWarning(Coordinate coordinate, Version selected, VersionRange violatedRange,
                                RequestPath winningPath, RequestPath violatingPath) {

    public String message() {
        return com.example.depres.error.VersionConflict.buildMessage(
                coordinate, selected, violatedRange, winningPath, violatingPath);
    }
}
