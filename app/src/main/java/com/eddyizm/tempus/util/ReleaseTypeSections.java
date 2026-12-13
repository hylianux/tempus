package com.eddyizm.tempus.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.eddyizm.tempus.subsonic.models.AlbumID3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Groups an artist's albums into sections by their full OpenSubsonic {@code releaseTypes}
 * list, the way Feishin's artist page does when it groups by "all release types":
 * an album tagged {@code album;live;bootleg} lands in the section keyed
 * {@code album/bootleg/live}, titled "Album • Bootleg • Live".
 *
 * <ul>
 *     <li>Albums flagged {@code isCompilation} go to one "compilation" section.</li>
 *     <li>Otherwise the types are trimmed, lower-cased and de-duplicated; the primary types
 *     (album, broadcast, ep, other, single) come first, then the secondary ones, each part
 *     sorted alphabetically, joined with {@link #KEY_SEPARATOR}.</li>
 *     <li>An album without any release type falls back to a guess from its song count.</li>
 * </ul>
 *
 * Sections are ordered by Feishin's default release-type priority (the primary type decides;
 * a key with no primary type uses its best-ranked secondary type), then alphabetically by key,
 * so plain "album" comes before "album/bootleg", "album/live" and so on.
 */
public final class ReleaseTypeSections {

    public static final String KEY_SEPARATOR = "/";
    /** Feishin's SEPARATOR_STRING. */
    public static final String TITLE_SEPARATOR = " • ";

    public static final String COMPILATION = "compilation";

    private static final List<String> PRIMARY_TYPES =
            Arrays.asList("album", "broadcast", "ep", "other", "single");

    /**
     * Feishin's default artist release-type order (its ArtistReleaseTypeItem enum order,
     * without "appears on", which Tempus shows in its own section).
     */
    private static final List<String> PRIORITY = Arrays.asList(
            "album",
            "audio drama",
            "audiobook",
            "broadcast",
            "compilation",
            "demo",
            "dj-mix",
            "ep",
            "field recording",
            "interview",
            "live",
            "mixtape/street",
            "other",
            "remix",
            "single",
            "soundtrack",
            "spokenword"
    );

    private static final int UNKNOWN_PRIORITY = 999;

    private ReleaseTypeSections() {
    }

    /** The release types of an album: trimmed, lower-cased, without blanks or duplicates. */
    @NonNull
    static List<String> normalizedTypes(@Nullable Collection<String> releaseTypes) {
        Set<String> types = new LinkedHashSet<>();
        if (releaseTypes != null) {
            for (String value : releaseTypes) {
                if (value == null) continue;
                // Navidrome reports each tag value on its own; a server that hands back the
                // raw "album;live" string gets it split here.
                for (String type : value.split(";")) {
                    String normalized = type.trim().toLowerCase(Locale.ROOT);
                    if (!normalized.isEmpty()) types.add(normalized);
                }
            }
        }
        return new ArrayList<>(types);
    }

    /** The section key an album is filed under; never blank. */
    @NonNull
    public static String sectionKey(@NonNull AlbumID3 album) {
        if (Boolean.TRUE.equals(album.isCompilation())) {
            return COMPILATION;
        }

        List<String> types = normalizedTypes(album.getReleaseTypes());
        if (types.isEmpty()) {
            return guessTypeFromSongCount(album);
        }

        List<String> primary = new ArrayList<>();
        List<String> secondary = new ArrayList<>();
        for (String type : types) {
            (PRIMARY_TYPES.contains(type) ? primary : secondary).add(type);
        }
        primary.sort(null);
        secondary.sort(null);
        primary.addAll(secondary);
        return String.join(KEY_SEPARATOR, primary);
    }

    @NonNull
    private static String guessTypeFromSongCount(@NonNull AlbumID3 album) {
        int songCount = album.getSongCount() != null ? album.getSongCount() : 0;
        if (songCount >= 8) {
            return "album";
        } else if (songCount <= 2) {
            return "single";
        } else {
            return "ep";
        }
    }

    /**
     * The parts of a section key. Splitting on "/" would cut MusicBrainz's own
     * "mixtape/street" in two, so that value is put back together.
     */
    @NonNull
    public static List<String> keyParts(@NonNull String key) {
        List<String> parts = new ArrayList<>();
        String[] raw = key.split(KEY_SEPARATOR, -1);
        for (int i = 0; i < raw.length; i++) {
            if (raw[i].equals("mixtape") && i + 1 < raw.length && raw[i + 1].equals("street")) {
                parts.add("mixtape/street");
                i++;
            } else if (!raw[i].isEmpty()) {
                parts.add(raw[i]);
            }
        }
        return parts;
    }

    private static int priority(String type) {
        int index = PRIORITY.indexOf(type);
        return index >= 0 ? index : UNKNOWN_PRIORITY;
    }

    static int sectionPriority(@NonNull String key) {
        List<String> parts = keyParts(key);
        for (String part : parts) {
            if (PRIMARY_TYPES.contains(part)) {
                return priority(part);
            }
        }
        int best = UNKNOWN_PRIORITY;
        for (String part : parts) {
            best = Math.min(best, priority(part));
        }
        return best;
    }

    /** Orders section keys the way Feishin orders its artist page sections. */
    public static final Comparator<String> SECTION_ORDER =
            Comparator.comparingInt(ReleaseTypeSections::sectionPriority)
                    .thenComparing(String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Comparator.naturalOrder());

    /**
     * Groups the albums into ordered sections. Albums keep their relative order inside a
     * section.
     */
    @NonNull
    public static LinkedHashMap<String, List<AlbumID3>> group(@NonNull List<AlbumID3> albums) {
        Map<String, List<AlbumID3>> byKey = new LinkedHashMap<>();
        for (AlbumID3 album : albums) {
            byKey.computeIfAbsent(sectionKey(album), k -> new ArrayList<>()).add(album);
        }

        List<String> keys = new ArrayList<>(byKey.keySet());
        keys.sort(SECTION_ORDER);

        LinkedHashMap<String, List<AlbumID3>> ordered = new LinkedHashMap<>();
        for (String key : keys) {
            ordered.put(key, byKey.get(key));
        }
        return ordered;
    }

    /** "alternate pressings" → "Alternate Pressings", like Feishin's titleCase. */
    @NonNull
    public static String titleCase(@NonNull String value) {
        StringBuilder out = new StringBuilder(value.length());
        boolean startOfWord = true;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isWhitespace(c)) {
                startOfWord = true;
                out.append(c);
            } else if (startOfWord) {
                out.append(Character.toUpperCase(c));
                startOfWord = false;
            } else {
                out.append(Character.toLowerCase(c));
            }
        }
        return out.toString();
    }

    /**
     * The title of a section. A key with one type uses {@code sectionTitle} (the plural
     * heading such as "Albums") when it knows the type; a combined key joins
     * {@code typeName} (the singular name such as "Album") of each part with
     * {@link #TITLE_SEPARATOR}. Either function returns null for a type it does not know,
     * which then gets title-cased.
     */
    @NonNull
    public static String title(@NonNull String key,
                               @NonNull Function<String, String> sectionTitle,
                               @NonNull Function<String, String> typeName) {
        List<String> parts = keyParts(key);
        if (parts.size() == 1) {
            String known = sectionTitle.apply(parts.get(0));
            if (known != null) return known;
        }

        List<String> names = new ArrayList<>(parts.size());
        for (String part : parts) {
            String known = typeName.apply(part);
            names.add(known != null ? known : titleCase(part));
        }
        return String.join(TITLE_SEPARATOR, names);
    }
}
