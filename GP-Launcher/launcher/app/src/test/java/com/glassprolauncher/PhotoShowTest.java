package com.glassprolauncher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Photos screensaver's list: every line is usable, credited and only ever points at Wikimedia. */
public class PhotoShowTest {

    @Test
    public void everyPhotoIsUsableAndCredited() throws Exception {
        File file = new File("src/main/assets/photos.txt");
        List<PhotoShow.Photo> photos = PhotoShow.parse(Files.newInputStream(file.toPath()));
        long lines = Files.readAllLines(file.toPath()).stream().filter(l -> !l.startsWith("#")).count();
        assertEquals(lines, photos.size()); // no line was skipped as malformed
        assertTrue(photos.size() > 100);
        Set<String> seen = new HashSet<>();
        for (PhotoShow.Photo p : photos) {
            assertTrue(p.path, p.path.matches("[0-9a-f]/[0-9a-f]{2}/[^/?#\\s]+\\.(jpg|JPG|jpeg)"));
            assertTrue(p.path, seen.add(p.path));
            assertTrue(p.path, !p.title.trim().isEmpty());
            assertTrue(p.path, p.credit.matches(".+ · (CC BY(-SA)? [234]\\.[05].*|CC0|Public domain|Free Art License)"));
        }
    }

    @Test
    public void onlyTheOfferedSecondsCount() {
        assertEquals(10, PhotoShow.validSeconds(null));
        assertEquals(10, PhotoShow.validSeconds("0"));
        assertEquals(10, PhotoShow.validSeconds("soon"));
        assertEquals(10, PhotoShow.validSeconds("60")); // no longer offered
        assertEquals(10, PhotoShow.validSeconds("10"));
        assertEquals(20, PhotoShow.validSeconds("20"));
        assertEquals(30, PhotoShow.validSeconds("30"));
    }

    @Test
    public void onlyTheOfferedClocksCount() {
        assertEquals("off", PhotoShow.validClock(null));
        assertEquals("off", PhotoShow.validClock("sundial"));
        for (String c : new String[]{"off", "date", "time", "both"}) assertEquals(c, PhotoShow.validClock(c));
    }

    @Test
    public void asksForThe4kSize() {
        assertEquals("https://thumb.wikimedia.org/wikipedia/commons/thumb/6/68/Seal.jpg/3840px-Seal.jpg",
                new PhotoShow.Photo("6/68/Seal.jpg", "Seal", "Someone · CC0").url());
    }
}
