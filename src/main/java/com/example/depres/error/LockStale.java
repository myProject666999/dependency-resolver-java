package com.example.depres.error;

import java.util.List;

import com.example.depres.model.Coordinate;
import com.example.depres.model.Version;
import com.example.depres.model.VersionRange;
import com.example.depres.resolve.RequestPath;

/**
 * The lock file does not match the resolution requested by the current inputs:
 * <ul>
 *   <li>the resolved graph contains a coordinate absent from the lock;</li>
 *   <li>the lock contains a coordinate that no longer appears in the graph;</li>
 *   <li>a lock-pinned version violates a hard range declared by a retained request.</li>
 * </ul>
 * The caller must regenerate the lock (without a lock, or after updating inputs); the
 * resolver never silently re-resolves around a stale lock.
 */
public final class LockStale extends LockException {

    private final List<Coordinate> coordinatesInGraphButNotLocked;
    private final List<Coordinate> coordinatesLockedButAbsent;
    private final List<ConstraintViolation> constraintViolations;

    public LockStale(List<Coordinate> inGraphNotLocked,
                     List<Coordinate> lockedButAbsent,
                     List<ConstraintViolation> constraintViolations) {
        super(buildMessage(inGraphNotLocked, lockedButAbsent, constraintViolations));
        this.coordinatesInGraphButNotLocked = List.copyOf(inGraphNotLocked);
        this.coordinatesLockedButAbsent = List.copyOf(lockedButAbsent);
        this.constraintViolations = List.copyOf(constraintViolations);
    }

    public List<Coordinate> coordinatesInGraphButNotLocked() {
        return coordinatesInGraphButNotLocked;
    }

    public List<Coordinate> coordinatesLockedButAbsent() {
        return coordinatesLockedButAbsent;
    }

    public List<ConstraintViolation> constraintViolations() {
        return constraintViolations;
    }

    /** One hard-range violation found while checking lock-pinned versions. */
    public record ConstraintViolation(Coordinate coordinate, Version pinned, VersionRange range,
                                      RequestPath winningPath, RequestPath violatingPath) {
    }

    private static String buildMessage(List<Coordinate> inGraphNotLocked,
                                       List<Coordinate> lockedButAbsent,
                                       List<ConstraintViolation> violations) {
        StringBuilder sb = new StringBuilder("锁文件已过期 (LockStale): ");
        if (!inGraphNotLocked.isEmpty()) {
            sb.append("解析图中存在但锁中缺失的坐标 ").append(renderCoords(inGraphNotLocked)).append("; ");
        }
        if (!lockedButAbsent.isEmpty()) {
            sb.append("锁中存在但解析图不再出现的坐标 ").append(renderCoords(lockedButAbsent)).append("; ");
        }
        for (ConstraintViolation v : violations) {
            sb.append("坐标 ").append(v.coordinate().key())
              .append(" 的锁定版本 ").append(v.pinned().raw())
              .append(" 不满足硬区间 ").append(v.range().raw())
              .append("（被违反请求路径: ").append(v.violatingPath().render()).append("）; ");
        }
        if (inGraphNotLocked.isEmpty() && lockedButAbsent.isEmpty() && violations.isEmpty()) {
            sb.append("坐标集合不一致");
        }
        return sb.toString();
    }

    private static String renderCoords(List<Coordinate> coords) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < coords.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(coords.get(i).key());
        }
        return sb.append(']').toString();
    }
}
