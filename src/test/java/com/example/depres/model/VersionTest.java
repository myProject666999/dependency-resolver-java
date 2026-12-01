package com.example.depres.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.depres.error.InvalidVersion;

class VersionTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "1", "1.0", "1.0.0", "12.34.56",
            "1.0-alpha", "1.0-alpha0", "1.0-alpha1",
            "1.0-beta", "1.0-beta2",
            "1.0-rc", "1.0-rc1", "1.0-rc10",
            "1.0-sp", "1.0-sp1", "9.9-sp99"
    })
    void acceptsSupportedGrammar(String raw) {
        Version v = Version.parse(raw);
        assertEquals(raw, v.raw());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", " ", "1.0-", "1.0-foo", "1.0-snapshot", "1.0-RC1", "1.0-Alpha",
            "1..0", ".1.0", "1.0.", "v1.0", "1.0-rc1.2", "1.0-rc-1",
            "1.0+build", "1-0", "1.0_0", "alpha1.0", "1.0-rc1-extra"
    })
    void rejectsOtherSpellings(String raw) {
        assertThrows(InvalidVersion.class, () -> Version.parse(raw));
    }

    @Test
    void nullIsInvalidVersion() {
        assertThrows(InvalidVersion.class, () -> Version.parse(null));
    }

    @Test
    void qualifierOrderMatchesSpec() {
        Version alpha = Version.parse("1.0-alpha");
        Version alpha1 = Version.parse("1.0-alpha1");
        Version beta = Version.parse("1.0-beta");
        Version rc = Version.parse("1.0-rc");
        Version rc1 = Version.parse("1.0-rc1");
        Version release = Version.parse("1.0");
        Version sp = Version.parse("1.0-sp");
        Version sp1 = Version.parse("1.0-sp1");

        assertTrue(alpha.compareTo(alpha1) < 0, "alpha 默认数字 0 应低于 alpha1");
        assertTrue(alpha1.compareTo(beta) < 0);
        assertTrue(beta.compareTo(rc) < 0);
        assertTrue(rc.compareTo(rc1) < 0);
        assertTrue(rc1.compareTo(release) < 0, "1.0-rc1 必须低于 1.0");
        assertTrue(release.compareTo(sp) < 0, "无限定词低于 sp（sp 缺省数字 0）");
        assertTrue(sp.compareTo(sp1) < 0, "1.0-sp 缺省数字 0 应低于 1.0-sp1");
        assertTrue(Version.parse("1.0").compareTo(Version.parse("1.0-sp1")) < 0,
                "题目明确要求 1.0 低于 1.0-sp1");
        assertTrue(Version.parse("1.0-rc1").compareTo(Version.parse("1.0")) < 0,
                "题目明确要求 1.0-rc1 低于 1.0");
    }

    @Test
    void numericSegmentsPadWithZeros() {
        assertEquals(0, Version.parse("1.0").compareTo(Version.parse("1.0.0")));
        assertEquals(0, Version.parse("1").compareTo(Version.parse("1.0.0")));
        assertTrue(Version.parse("1.9").compareTo(Version.parse("1.10")) < 0,
                "数字段按数值比较，9 < 10");
        assertTrue(Version.parse("1.0.9").compareTo(Version.parse("1.0.10")) < 0);
        assertTrue(Version.parse("2.0-rc1").compareTo(Version.parse("2.0")) < 0);
        assertTrue(Version.parse("1.9.9").compareTo(Version.parse("1.10.0")) < 0);
    }

    @Test
    void equalityIsNormalizedAndHashCodeConsistent() {
        Version a = Version.parse("1.0");
        Version b = Version.parse("1.0.0");
        assertEquals(a, b);
        assertEquals(b, a);
        assertEquals(a.hashCode(), b.hashCode(), "equals 相等的版本 hashCode 必须一致");
        assertEquals(Version.parse("1.0-rc"), Version.parse("1.0-rc0"));
        assertEquals(Version.parse("1.0-sp"), Version.parse("1.0-sp0"));
    }

    @Test
    void totalOrderIsTransitiveAndSortable() {
        List<String> raws = List.of(
                "1.0-sp2", "1.0", "1.0-rc2", "1.0-alpha", "1.0-beta1",
                "1.0-rc10", "1.0-rc1", "1.0-sp1", "1.0.0", "1.1", "1.0-beta");
        List<Version> versions = new ArrayList<>(raws.stream().map(Version::parse).toList());
        List<Version> sorted = versions.stream().sorted().toList();
        // The comparator must yield a non-decreasing sequence (the 1.0/1.0.0 pair is equal).
        for (int i = 1; i < sorted.size(); i++) {
            assertTrue(sorted.get(i - 1).compareTo(sorted.get(i)) <= 0);
        }
        assertEquals(versions.size(), sorted.size());
        List<String> sortedRaw = sorted.stream().map(Version::raw).toList();
        assertTrue(sortedRaw.indexOf("1.0-alpha") < sortedRaw.indexOf("1.0-beta"));
        assertTrue(sortedRaw.indexOf("1.0-beta") < sortedRaw.indexOf("1.0-rc1"));
        assertTrue(sortedRaw.indexOf("1.0-rc1") < sortedRaw.indexOf("1.0-rc2"));
        assertTrue(sortedRaw.indexOf("1.0-rc2") < sortedRaw.indexOf("1.0-rc10"));
        assertTrue(sortedRaw.indexOf("1.0-rc10") < sortedRaw.indexOf("1.0"));
        assertTrue(sortedRaw.indexOf("1.0") < sortedRaw.indexOf("1.0-sp1"));
        assertTrue(sortedRaw.indexOf("1.0-sp1") < sortedRaw.indexOf("1.0-sp2"));
        // Numeric core segments are compared first and dominate the qualifier:
        // 1.0-sp2 has core 1.0 < core 1.1 of 1.1, so it sorts before 1.1 regardless of sp.
        assertTrue(sortedRaw.indexOf("1.0-sp2") < sortedRaw.indexOf("1.1"));
    }

    @Test
    void coreSegmentDifferenceDominatesQualifier() {
        assertTrue(Version.parse("1.0-sp99").compareTo(Version.parse("1.1")) < 0);
        assertTrue(Version.parse("1.9-rc1").compareTo(Version.parse("1.10")) < 0);
        assertTrue(Version.parse("2.0-alpha").compareTo(Version.parse("1.99.99")) > 0);
    }

    @Test
    void invalidVersionCarriesPathWhenProvided() {
        InvalidVersion ex = assertThrows(InvalidVersion.class,
                () -> Version.parse("bad.version", "root -> g:A:1.0 -> g:C:bad"));
        assertTrue(ex.getMessage().contains("bad.version"));
        assertTrue(ex.getMessage().contains("root -> g:A:1.0 -> g:C:bad"));
        assertEquals("bad.version", ex.raw());
    }
}
