package com.eddyizm.tempus.util;

import static org.junit.Assert.assertEquals;

import com.eddyizm.tempus.subsonic.models.AlbumID3;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RunWith(JUnit4.class)
public class ReleaseTypeSectionsTest {

    private static AlbumID3 album(String name, String... releaseTypes) {
        AlbumID3 album = new AlbumID3();
        album.setName(name);
        album.setSongCount(10);
        album.setReleaseTypes(Arrays.asList(releaseTypes));
        return album;
    }

    private static final Map<String, String> SECTION_TITLES = Map.of(
            "album", "Albums", "ep", "EPs", "single", "Singles", "compilation", "Compilations");
    private static final Map<String, String> TYPE_NAMES = Map.of(
            "album", "Album", "ep", "EP", "single", "Single", "live", "Live",
            "compilation", "Compilation", "mixtape/street", "Mixtape");

    private static String title(String key) {
        return ReleaseTypeSections.title(key, SECTION_TITLES::get, TYPE_NAMES::get);
    }

    @Test
    public void sectionKey_isTheWholeListPrimaryFirstThenSecondaryAlphabetically() {
        assertEquals("album/bootleg/live", ReleaseTypeSections.sectionKey(album("a", "album", "live", "bootleg")));
        assertEquals("album/remasters", ReleaseTypeSections.sectionKey(album("a", "Album", "Remasters")));
        assertEquals("album/alternate pressings", ReleaseTypeSections.sectionKey(album("a", "album", "alternate pressings")));
        assertEquals("single/vinyl", ReleaseTypeSections.sectionKey(album("a", "vinyl", "single")));
        assertEquals("ep/live", ReleaseTypeSections.sectionKey(album("a", " EP ", "live", "Live", "")));
        assertEquals("album", ReleaseTypeSections.sectionKey(album("a", "album")));
        // One joined string from a server that does not split the tag.
        assertEquals("album/bootleg/live", ReleaseTypeSections.sectionKey(album("a", "album;live;bootleg")));
    }

    @Test
    public void sectionKey_compilationFlagWinsLikeFeishin() {
        AlbumID3 compilation = album("c", "album", "compilation");
        compilation.setCompilation(true);
        assertEquals("compilation", ReleaseTypeSections.sectionKey(compilation));
        // Without the flag the type list still decides.
        assertEquals("album/compilation", ReleaseTypeSections.sectionKey(album("c", "album", "compilation")));
    }

    @Test
    public void sectionKey_fallsBackToTheSongCount() {
        AlbumID3 none = new AlbumID3();
        none.setSongCount(2);
        none.setReleaseTypes(Collections.singletonList("  "));
        assertEquals("single", ReleaseTypeSections.sectionKey(none));
    }

    @Test
    public void title_matchesFeishinNaming() {
        assertEquals("Albums", title("album"));
        assertEquals("Compilations", title("compilation"));
        assertEquals("Album • Live", title("album/live"));
        assertEquals("Album • Bootleg • Live", title("album/bootleg/live"));
        assertEquals("Album • Alternate Pressings", title("album/alternate pressings"));
        assertEquals("EP • Live", title("ep/live"));
        assertEquals("Single • Vinyl", title("single/vinyl"));
        assertEquals("Album • Tribute", title("album/tribute"));
        assertEquals("Album • Mixtape", title("album/mixtape/street"));
        assertEquals("Bootleg", title("bootleg"));
    }

    @Test
    public void group_putsPlainAlbumsFirstAndKeepsTheAlbumOrder() {
        List<AlbumID3> albums = new ArrayList<>(Arrays.asList(
                album("single", "single", "vinyl"),
                album("live2", "album", "live", "bootleg"),
                album("studio2", "album"),
                album("remaster", "album", "remasters"),
                album("ep", "ep", "live"),
                album("live", "album", "live"),
                album("studio1", "album"),
                album("pressing", "album", "alternate pressings"),
                album("tribute", "album", "tribute"),
                album("plainEp", "ep")
        ));
        AlbumID3 compilation = album("comp", "album", "compilation");
        compilation.setCompilation(true);
        albums.add(compilation);

        LinkedHashMap<String, List<AlbumID3>> sections = ReleaseTypeSections.group(albums);

        assertEquals(Arrays.asList(
                "album",
                "album/alternate pressings",
                "album/bootleg/live",
                "album/live",
                "album/remasters",
                "album/tribute",
                "compilation",
                "ep",
                "ep/live",
                "single/vinyl"
        ), new ArrayList<>(sections.keySet()));
        assertEquals("studio2", sections.get("album").get(0).getName());
        assertEquals("studio1", sections.get("album").get(1).getName());
    }
}
