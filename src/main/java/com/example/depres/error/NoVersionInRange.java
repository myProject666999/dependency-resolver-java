package com.example.depres.error;

import java.util.List;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;
import com.example.depres.model.VersionRange;
import com.example.depres.resolve.RequestPath;

/**
 * A winning hard range request found no published version inside its interval. This is a
 * resolution failure distinct from {@link VersionConflict} (the latter is the
 * post-traversal check over retained requests against an already selected version).
 */
public final class NoVersionInRange extends DepresException {

    private final Coordinate coordinate;
    private final VersionRange range;
    private final RequestPath path;
    private final List<String> available;

    public NoVersionInRange(Coordinate coordinate, VersionRange range, RequestPath path,
                            List<String> availableRaw) {
        super("坐标 " + coordinate.key() + " 的硬区间 " + range.raw()
                + " 在仓库已发布版本中没有任何匹配版本；声明路径: " + path.render()
                + "；仓库返回版本: " + availableRaw);
        this.coordinate = coordinate;
        this.range = range;
        this.path = path;
        this.available = List.copyOf(availableRaw);
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public VersionRange range() {
        return range;
    }

    public RequestPath path() {
        return path;
    }

    public List<String> available() {
        return available;
    }
}
