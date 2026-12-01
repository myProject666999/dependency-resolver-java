package com.example.depres.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.depres.error.InvalidRange;

class VersionRangeTest {

    private static Version v(String raw) {
        return Version.parse(raw);
    }

    @Test
    void halfOpenRangeIncludesLowerAndPreReleaseOfUpper() {
        VersionRange range = VersionRange.parse("[1.0,2.0)");
        assertTrue(range.contains(v("1.0")), "下界闭区间包含 1.0");
        assertTrue(range.contains(v("1.5")));
        assertTrue(range.contains(v("1.9.9")));
        assertTrue(range.contains(v("2.0-rc1")), "题目关键断言: [1.0,2.0) 包含 2.0-rc1");
        assertTrue(range.contains(v("2.0-rc")), "2.0-rc(=rc0) 同样低于 2.0");
        assertFalse(range.contains(v("2.0")), "上界开区间排除 2.0 正式版");
        assertFalse(range.contains(v("2.0-sp1")), "2.0-sp1 高于 2.0，不在区间");
        assertFalse(range.contains(v("2.1")));
        assertFalse(range.contains(v("0.9")));
    }

    @Test
    void exactSingleVersionBracket() {
        VersionRange range = VersionRange.parse("[1.5]");
        assertTrue(range.contains(v("1.5")));
        assertTrue(range.contains(v("1.5.0")), "1.5 与 1.5.0 相等");
        assertFalse(range.contains(v("1.5-rc1")), "rc 低于 1.5");
        assertFalse(range.contains(v("1.5-sp1")), "sp 高于 1.5");
        assertFalse(range.contains(v("1.6")));
    }

    @Test
    void openLowerUnboundedUpperAndBareLowerForms() {
        VersionRange below = VersionRange.parse("(,1.5]");
        assertTrue(below.contains(v("1.5")));
        assertTrue(below.contains(v("1.0")));
        assertTrue(below.contains(v("1.5-rc1")));
        assertTrue(below.contains(v("0.0.1")));
        assertFalse(below.contains(v("1.5-sp1")));
        assertFalse(below.contains(v("1.6")));

        VersionRange from = VersionRange.parse("[1.0,)");
        assertTrue(from.contains(v("1.0")));
        assertTrue(from.contains(v("99.0")));
        assertFalse(from.contains(v("0.9")));

        VersionRange openBoth = VersionRange.parse("(1.0,2.0]");
        assertFalse(openBoth.contains(v("1.0")), "开下界排除 1.0");
        assertFalse(openBoth.contains(v("1.0-rc1")), "1.0-rc1 按限定词顺序低于 1.0，开下界排除");
        assertFalse(openBoth.contains(v("1.0-alpha")));
        assertTrue(openBoth.contains(v("1.0.1")));
        assertTrue(openBoth.contains(v("2.0")), "上界闭包含 2.0 正式版");
        assertTrue(openBoth.contains(v("2.0-rc1")), "闭上界 2.0 按版本序包含低于它的 2.0-rc1");
        assertFalse(openBoth.contains(v("2.0-sp1")), "2.0-sp1 按限定词序高于 2.0，不在闭区间内");
    }

    @Test
    void rcOfClosedUpperIsContainedWhenUpperInclusive() {
        // [1.0,2.0] with closed upper contains 2.0-rc1 (rc < release 2.0), but not 2.0-sp1 (sp > release).
        VersionRange closedUpper = VersionRange.parse("[1.0,2.0]");
        assertTrue(closedUpper.contains(v("2.0-rc1")));
        assertTrue(closedUpper.contains(v("2.0")));
        assertFalse(closedUpper.contains(v("2.0-sp1")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[1.0,2.0",          // 缺少右括号
            "[2.0,1.0]",         // 下界高于上界
            "(2.0,1.0]",         // 下界高于上界（开下界同样比较）
            "(1.0,1.0)",         // 相等边界且两端开 -> 空区间
            "[1.0,1.0)",         // 相等边界且上界开 -> 空区间
            "(1.0,1.0]",         // 相等边界且下界开 -> 空区间
            "[1.0,2.0,3.0]",     // 逗号过多
            "(1.5)",             // 无逗号且不是 [v]
            "[1.0,bad]",         // 边界版本非法
            "[1.0-xyz,2.0]",    // 下界版本非法
            "<1.0,2.0)",         // 左边界符号非法
            "1.0,2.0]",          // 缺少左括号
            "",
            "   "
    })
    void invalidRangesThrowInvalidRange(String raw) {
        InvalidRange ex = assertThrows(InvalidRange.class, () -> VersionRange.parse(raw, "root -> g:C:" + raw));
        assertEquals(raw.isBlank() ? String.valueOf(raw) : raw, ex.raw());
        assertTrue(ex.path().contains("root -> g:C:"), "错误必须带声明路径");
        assertTrue(!ex.reason().isBlank());
    }

    @Test
    void whitespaceAroundBoundsIsTolerated() {
        VersionRange range = VersionRange.parse("[ 1.0 , 2.0 )");
        assertTrue(range.contains(v("1.0")));
        assertTrue(range.contains(v("2.0-rc1")));
        assertFalse(range.contains(v("2.0")));
    }

    @Test
    void highestContainedPicksPreReleaseAsSpecScenario() {
        List<Version> published = List.of(
                v("1.0"), v("1.5"), v("2.0-rc1"), v("2.0"), v("2.1"));
        VersionRange range = VersionRange.parse("[1.0,2.0)");
        Version best = range.highestContained(published);
        assertEquals("2.0-rc1", best.raw(), "区间场景验收：最高匹配是 2.0-rc1，而不是 2.0");
    }

    @Test
    void highestContainedReturnsNullWhenNothingMatches() {
        VersionRange range = VersionRange.parse("[3.0,4.0)");
        assertEquals(null, range.highestContained(List.of(v("1.0"), v("2.0"))));
    }
}
