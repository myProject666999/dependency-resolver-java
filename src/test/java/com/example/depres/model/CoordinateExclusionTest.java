package com.example.depres.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class CoordinateExclusionTest {

    @Test
    void coordinateKeyAndParse() {
        Coordinate c = Coordinate.parse("g:A");
        assertEquals("g", c.group());
        assertEquals("A", c.name());
        assertEquals("g:A", c.key());
        assertEquals("g:A:1.0", c.withVersion("1.0"));
        assertEquals(Coordinate.of("g", "A"), c);
        assertEquals(0, c.compareTo(Coordinate.parse("g:A")));
    }

    @Test
    void coordinateOrderIsUtf8ByteOrder() {
        List<Coordinate> coords = new ArrayList<>(List.of(
                Coordinate.of("g", "a"),
                Coordinate.of("g", "B"),
                Coordinate.of("g", "A"),
                Coordinate.of("a", "A")));
        coords.sort(Coordinate::compareTo);
        // UTF-8 bytes: 'a' group (0x61) > 'g' (0x67)? Wait: 'a'=97 < 'g'=103, so group a first.
        // Within group g: names A=65 < B=66 < a=97.
        assertEquals(List.of("a:A", "g:A", "g:B", "g:a"),
                coords.stream().map(Coordinate::key).toList());
    }

    @Test
    void exclusionMatching() {
        Coordinate c = Coordinate.of("g", "C");
        assertTrue(Exclusion.parse("g:C").matches(c));
        assertFalse(Exclusion.parse("g:D").matches(c));
        assertTrue(Exclusion.parse("g:*").matches(Coordinate.of("g", "anything")));
        assertFalse(Exclusion.parse("g:*").matches(Coordinate.of("other", "C")));
        assertTrue(Exclusion.parse("*:C").matches(Coordinate.of("anygroup", "C")));
        assertFalse(Exclusion.parse("*:C").matches(Coordinate.of("anygroup", "D")));
        assertTrue(Exclusion.ALL.matches(Coordinate.of("whatever", "x")));
        assertTrue(new Exclusion("*", "*").matches(c));
    }

    @Test
    void exclusionTokensRoundTrip() {
        assertEquals("g:C", Exclusion.parse("g:C").token());
        assertEquals("g:*", Exclusion.parse("g:*").token());
        assertEquals("*:C", Exclusion.parse("*:C").token());
        assertEquals("*:*", Exclusion.parse("*:*").token());
    }

    @Test
    void malformedCoordinatesAndExclusionsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse("no-colon"));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse("g:A:extra"));
        assertThrows(IllegalArgumentException.class, () -> new Coordinate("", "A"));
        assertThrows(IllegalArgumentException.class, () -> new Coordinate("g", ""));
        assertThrows(IllegalArgumentException.class, () -> Exclusion.parse("g"));
        assertThrows(IllegalArgumentException.class, () -> Exclusion.parse("g:"));
        assertThrows(IllegalArgumentException.class, () -> Exclusion.parse(":C"));
    }
}
