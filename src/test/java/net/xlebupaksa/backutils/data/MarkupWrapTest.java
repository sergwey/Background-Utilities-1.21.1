package net.xlebupaksa.backutils.data;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wrapping a line of markup to a width, and the written line break.
 *
 * <p>The width is measured through a function the caller supplies, so the tests here measure what
 * the game measures: characters, with the tags left out. What they pin is the rules the class
 * documents — a row never exceeds the width, the visible text survives the wrapping, and a tag open
 * at a break is reopened on the row under it rather than closed and forgotten.
 */
class MarkupWrapTest {

    /** Measures what a viewer sees: the text with the markup tags taken out. */
    private static int visible(String text) {
        return text.replaceAll("<[^>]+>", "").length();
    }

    @Test
    void plainTextWrapsOnSpaces() {
        List<String> rows = MarkupWrap.wrapByWidth("hello world, this is a long line", 10, MarkupWrapTest::visible);
        assertEquals(List.of("hello", "world,", "this is a", "long line"), rows);
        for (String row : rows) assertTrue(visible(row) <= 10, row);
    }

    @Test
    void aWordWiderThanTheLineIsCut() {
        assertEquals(List.of("abcd", "efgh", "ij"), MarkupWrap.wrapByWidth("abcdefghij", 4, MarkupWrapTest::visible));
    }

    @Test
    void aTagOpenAtABreakIsReopenedOnTheNextRow() {
        List<String> rows = MarkupWrap.wrapByWidth("<bold>hello world</bold>", 5, MarkupWrapTest::visible);
        assertEquals(List.of("<bold>hello", "<bold>world</bold>"), rows);
    }

    @Test
    void aWrappedLineIsNeverEmpty() {
        assertEquals(List.of(""), MarkupWrap.wrapByWidth("", 10, MarkupWrapTest::visible));
        assertEquals(List.of(""), MarkupWrap.wrapByWidth(null, 10, MarkupWrapTest::visible));
    }

    @Test
    void theWrittenBreakBecomesARealOne() {
        assertEquals("one\ntwo", MarkupWrap.withLineBreaks("one\\ntwo"));
        assertNull(MarkupWrap.withLineBreaks(null));
        // A line with no break is handed back as it was typed.
        assertEquals("<bold>one</bold>", MarkupWrap.withLineBreaks("<bold>one</bold>"));
    }

    @Test
    void aTagOpenAtABreakIsReopenedNotClosed() {
        String broken = MarkupWrap.withLineBreaks("<bold>one\\ntwo</bold>");
        assertEquals("<bold>one\n<bold>two</bold>", broken);
    }

    @Test
    void truncatingCutsToTheWidthAndSaysSo() {
        assertEquals("hello...", MarkupWrap.truncate("hello world", 8, MarkupWrapTest::visible));
        assertEquals("short", MarkupWrap.truncate("short", 10, MarkupWrapTest::visible));
        assertEquals("", MarkupWrap.truncate(null, 10, MarkupWrapTest::visible));
    }
}
