package com.example.depres.error;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;
import com.example.depres.model.VersionRange;
import com.example.depres.resolve.RequestPath;

/**
 * Post-resolution check failure: a hard range declared by a request in the retained graph
 * does not contain the version finally selected for its coordinate.
 *
 * <p>The message records the selected version, the violated range, and the paths of both
 * requests involved: the winning request that determined the selected version and the
 * violating request (which itself lost mediation but whose hard constraint is still
 * checked).
 */
public final class VersionConflict extends DepresException {

    private final Coordinate coordinate;
    private final Version selected;
    private final VersionRange violatedRange;
    private final RequestPath winningPath;
    private final RequestPath violatingPath;

    public VersionConflict(Coordinate coordinate, Version selected, VersionRange violatedRange,
                           RequestPath winningPath, RequestPath violatingPath) {
        super(buildMessage(coordinate, selected, violatedRange, winningPath, violatingPath));
        this.coordinate = coordinate;
        this.selected = selected;
        this.violatedRange = violatedRange;
        this.winningPath = winningPath;
        this.violatingPath = violatingPath;
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public Version selected() {
        return selected;
    }

    public VersionRange violatedRange() {
        return violatedRange;
    }

    public RequestPath winningPath() {
        return winningPath;
    }

    public RequestPath violatingPath() {
        return violatingPath;
    }

    public static String buildMessage(Coordinate coordinate, Version selected, VersionRange range,
                                      RequestPath winningPath, RequestPath violatingPath) {
        return "版本冲突: 坐标 " + coordinate.key()
                + " 最终选定版本 " + selected.raw()
                + "，但请求声明的硬区间 " + range.raw()
                + " 不包含该版本。"
                + " 胜出请求路径: " + (winningPath == null ? "?" : winningPath.render())
                + "；被违反请求路径: " + (violatingPath == null ? "?" : violatingPath.render())
                + "。";
    }
}
