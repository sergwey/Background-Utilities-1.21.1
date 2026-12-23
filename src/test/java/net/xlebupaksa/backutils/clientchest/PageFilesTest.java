package net.xlebupaksa.backutils.clientchest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The client chest's page files: the half of the chest that costs a player their library if it is
 * wrong, and the half that needs no game running to exercise.
 *
 * <p>A page is one compressed NBT file named {@code page<number>.nbt}; an empty page has no file at
 * all. What is pinned here is the three rules the class states: a page is never written in place, a
 * page that cannot be read is set aside rather than deleted, and the folder is the authority on which
 * pages exist.
 */
class PageFilesTest {

    @TempDir
    Path folder;

    @Test
    void onlyPageFilesCountAsPages() {
        assertEquals(0, PageFiles.pageOf("page0.nbt"));
        assertEquals(17, PageFiles.pageOf("page17.nbt"));
        assertEquals(-1, PageFiles.pageOf("page.nbt"));
        assertEquals(-1, PageFiles.pageOf("pageX.nbt"));
        assertEquals(-1, PageFiles.pageOf("page-1.nbt"));
        assertEquals(-1, PageFiles.pageOf("corrupt_page3_123.nbt"));
        assertEquals(-1, PageFiles.pageOf("page_names.json"));
    }

    @Test
    void aPageRoundTripsThroughItsFile() throws IOException {
        PageFiles files = new PageFiles(folder);
        CompoundTag tag = new CompoundTag();
        tag.putString("Name", "{\"text\":\"Dev\"}");
        files.write(3, tag);

        assertTrue(files.exists(3));
        assertEquals("{\"text\":\"Dev\"}", files.read(3).getString("Name"));
        assertEquals(Set.of(3), files.pages());

        // The temporary the write went through is gone: the folder holds the page and nothing else.
        try (Stream<Path> listing = Files.list(folder)) {
            assertEquals(List.of("page3.nbt"),
                    listing.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void anEmptyPageDirectoryReadsAsNoPages() {
        PageFiles files = new PageFiles(folder.resolve("never-created"));
        assertTrue(files.pages().isEmpty());
        assertTrue(files.quarantined().isEmpty());
        assertFalse(files.exists(0));
    }

    @Test
    void aPageThatCannotBeReadIsSetAsideRatherThanDeleted() throws IOException {
        PageFiles files = new PageFiles(folder);
        Files.write(files.path(5), new byte[]{1, 2, 3, 4});

        assertThrows(IOException.class, () -> files.read(5));

        Path setAside = files.quarantine(5);
        assertTrue(Files.exists(setAside));
        assertFalse(files.exists(5));
        assertTrue(setAside.getFileName().toString().startsWith("corrupt_page5_"));
        assertEquals(List.of(setAside), files.quarantined());
        // Set aside is no longer a page: the folder answers with nothing.
        assertTrue(files.pages().isEmpty());
    }

    @Test
    void deletingTakesThePageAwayAndSaysWhetherThereWasOne() throws IOException {
        PageFiles files = new PageFiles(folder);
        CompoundTag tag = new CompoundTag();
        tag.putString("k", "v");
        files.write(1, tag);
        files.write(9, tag);

        assertTrue(files.delete(1));
        assertFalse(files.exists(1));
        assertFalse(files.delete(1));
        assertEquals(new TreeSet<>(Set.of(9)), files.pages());
    }

    @Test
    void anOldLibraryIsMovedInWithoutOverwritingWhatIsHere() throws IOException {
        Path old = folder.resolve("old");
        Files.createDirectories(old);
        CompoundTag oldTag = new CompoundTag();
        oldTag.putString("from", "old");
        NbtIo.writeCompressed(oldTag, old.resolve("page1.nbt"));
        Files.writeString(old.resolve("page_names.json"), "{\"1\":\"Old\"}");
        Files.writeString(old.resolve("notes.txt"), "not a page");

        PageFiles files = new PageFiles(folder.resolve("new"));
        CompoundTag mine = new CompoundTag();
        mine.putString("from", "new");
        files.write(2, mine);

        assertEquals(2, files.migrateFrom(old));

        assertEquals("old", files.read(1).getString("from"));
        assertEquals("new", files.read(2).getString("from"));
        assertFalse(Files.exists(old.resolve("page1.nbt")));
        // Whatever is not a page is left where it was.
        assertTrue(Files.exists(old.resolve("notes.txt")));

        // A second pass moves nothing: what is already here is not replaced.
        assertEquals(0, files.migrateFrom(old));
    }
}
