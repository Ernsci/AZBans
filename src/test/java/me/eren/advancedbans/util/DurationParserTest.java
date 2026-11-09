package me.eren.advancedbans.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DurationParserTest {

    @Test
    void parsesSeconds() throws Exception {
        assertEquals(30_000L, DurationParser.parseToMillis("30s"));
    }

    @Test
    void parsesMinutes() throws Exception {
        assertEquals(15 * 60_000L, DurationParser.parseToMillis("15m"));
    }

    @Test
    void parsesHours() throws Exception {
        assertEquals(2 * 3_600_000L, DurationParser.parseToMillis("2h"));
    }

    @Test
    void parsesDays() throws Exception {
        assertEquals(7 * 86_400_000L, DurationParser.parseToMillis("7d"));
    }

    @Test
    void parsesWeeks() throws Exception {
        assertEquals(2 * 604_800_000L, DurationParser.parseToMillis("2w"));
    }

    @Test
    void parsesMonthsAs30Days() throws Exception {
        assertEquals(2_592_000_000L, DurationParser.parseToMillis("1mo"));
    }

    @Test
    void parsesYearsAs365Days() throws Exception {
        assertEquals(31_536_000_000L, DurationParser.parseToMillis("1y"));
    }

    @Test
    void parsesCombinations() throws Exception {
        assertEquals(86_400_000L + 12 * 3_600_000L, DurationParser.parseToMillis("1d12h"));
    }

    @Test
    void parsesCombinationsWithSpace() throws Exception {
        assertEquals(86_400_000L + 12 * 3_600_000L, DurationParser.parseToMillis("1d 12h"));
    }

    @Test
    void rejectsZero() {
        DurationParser.DurationParseException e = assertThrows(DurationParser.DurationParseException.class,
                () -> DurationParser.parseToMillis("0s"));
        assertEquals("Invalid duration '0s': duration must be greater than zero", e.getMessage());
    }

    @Test
    void rejectsNegative() {
        assertThrows(DurationParser.DurationParseException.class, () -> DurationParser.parseToMillis("-5m"));
    }

    @Test
    void rejectsGarbage() {
        assertThrows(DurationParser.DurationParseException.class, () -> DurationParser.parseToMillis("abc"));
    }

    @Test
    void rejectsBlank() {
        assertThrows(DurationParser.DurationParseException.class, () -> DurationParser.parseToMillis(""));
    }

    @Test
    void rejectsTrailingJunk() {
        assertThrows(DurationParser.DurationParseException.class, () -> DurationParser.parseToMillis("1hxyz"));
    }

    @Test
    void rejectsHugeNumber() {
        assertThrows(DurationParser.DurationParseException.class,
                () -> DurationParser.parseToMillis("999999999999999999999y"));
    }
}
