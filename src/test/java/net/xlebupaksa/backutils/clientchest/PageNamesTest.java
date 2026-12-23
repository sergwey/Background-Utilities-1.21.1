package net.xlebupaksa.backutils.clientchest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The names a player gives their client chest's pages.
 *
 * <p>A name is a label on the page in front of you: it may move to another page, it answers without
 * case, and it is kept beside the pages in one file written whole. A file that will not parse is set
 * aside rather than read as "no names", which would have the next save replace every name the player
 * had.
 */
class PageNamesTest {

    @TempDir
    Path folder;

    @Test
    void aNameIsGivenTakenAwayAndAnswered() {
        PageNames names = new PageNames(folder);
        names.load();

        assertTrue(names.set(1, "Gear"));
        assertEquals("Gear", names.nameOf(1));
        assertEquals(1, names.pageOf("gear"));
        assertEquals(-1, names.pageOf("nothing"));

        // A name already in use is taken over rather than refused: the page that had it loses it.
        assertTrue(names.set(2, "gear"));
        assertEquals("", names.nameOf(1));
        assertEquals(2, names.pageOf("GEAR"));

        // Naming a page the same name it already has changes nothing.
        assertFalse(names.set(2, "gear"));
        // Naming it nothing takes the name away.
        assertTrue(names.set(2, "   "));
        assertEquals("", names.nameOf(2));
        assertTrue(names.named().isEmpty());
    }

    @Test
    void aLongNameIsCutToFortyCharacters() {
        PageNames names = new PageNames(folder);
        names.set(0, "x".repeat(PageNames.MAX_LENGTH + 20));
        assertEquals(PageNames.MAX_LENGTH, names.nameOf(0).length());
        assertFalse(names.set(-1, "no such page"));
    }

    @Test
    void namesSurviveASaveAndLoad() {
        PageNames names = new PageNames(folder);
        names.set(1, "Gear");
        names.set(4, "Ores");
        names.save();

        PageNames again = new PageNames(folder);
        again.load();
        assertEquals("Gear", again.nameOf(1));
        assertEquals("Ores", again.nameOf(4));
        assertEquals(List.of(1, 4), again.named());
    }

    @Test
    void aBrokenNamesFileIsSetAsideRatherThanReadAsNothing() throws IOException {
        Path file = folder.resolve("page_names.json");
        Files.createDirectories(folder);
        Files.writeString(file, "not json at all", StandardCharsets.UTF_8);

        PageNames names = new PageNames(folder);
        names.load();

        assertTrue(names.named().isEmpty());
        // The file was moved aside, not deleted and not replaced, so the names can be recovered.
        try (var listing = Files.list(folder)) {
            List<String> left = listing.map(p -> p.getFileName().toString()).toList();
            assertFalse(left.contains("page_names.json"));
            assertTrue(left.stream().anyMatch(n -> n.startsWith("corrupt_page_names")), left.toString());
        }
    }
}
