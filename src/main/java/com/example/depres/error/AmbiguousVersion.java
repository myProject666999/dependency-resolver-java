package com.example.depres.error;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;

/**
 * The repository publishes two distinct version strings that compare equal under the
 * resolver's normalization (for example {@code 1.0} and {@code 1.0.0}). The resolver
 * refuses to pick one arbitrarily: loading the version catalog fails.
 */
public final class AmbiguousVersion extends DepresException {

    private final Coordinate coordinate;
    private final Version first;
    private final Version second;

    public AmbiguousVersion(Coordinate coordinate, Version first, Version second) {
        super("坐标 " + coordinate.key() + " 的版本列表中存在比较结果相等的两个版本字符串: "
                + first.raw() + " 与 " + second.raw()
                + "（规范化后同为 " + first.compareKey() + "），拒绝任意取舍。");
        this.coordinate = coordinate;
        this.first = first;
        this.second = second;
    }

    public Coordinate coordinate() {
        return coordinate;
    }

    public Version first() {
        return first;
    }

    public Version second() {
        return second;
    }
}
