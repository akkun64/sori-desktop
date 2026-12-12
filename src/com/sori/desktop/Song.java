package com.sori.desktop;

import com.sori.plus.net.Json;
import com.sori.plus.yt.Yt;

import java.io.File;
import java.util.Map;

/** A track: a local file (id = its absolute path) or a YouTube Music song (id = "yt:" + videoId). */
final class Song {
    String id;
    String title = "", artist = "", album = "", albumArtist = "", thumb;
    long durationMs;
    int trackNo, year;
    long added;
    /** In the library (local files always; YouTube songs once saved). Otherwise only known from a queue. */
    boolean saved;

    boolean isYt() {
        return id.startsWith("yt:");
    }

    String videoId() {
        return isYt() ? id.substring(3) : null;
    }

    File file() {
        return isYt() ? null : new File(id);
    }

    String artistOrUnknown() {
        return artist == null || artist.isEmpty() ? "<unknown>" : artist;
    }

    String albumArtistOrArtist() {
        return albumArtist != null && !albumArtist.isEmpty() ? albumArtist : primaryArtist();
    }

    /** The first credited artist ("Daft Punk" of "Daft Punk, Pharrell Williams"). */
    String primaryArtist() {
        String a = artistOrUnknown();
        String p = a.split(", | & | feat\\.| ft\\.| x ")[0].trim();
        return p.isEmpty() ? a : p;
    }

    String albumOrUnknown() {
        return album == null || album.isEmpty() ? "<unknown>" : album;
    }

    /** Groups songs into albums (same album name and album artist). */
    String albumKey() {
        return (albumOrUnknown() + "\0" + albumArtistOrArtist()).toLowerCase();
    }

    /** Folder shown in the Folders tab. */
    String folder() {
        return isYt() ? "Streamed songs" : new File(id).getParent();
    }

    static Song of(Yt.Track t) {
        Song s = new Song();
        s.id = "yt:" + t.videoId;
        s.title = t.title == null ? "" : t.title;
        s.artist = t.artist == null ? "" : t.artist;
        s.album = t.album == null ? "" : t.album;
        s.albumArtist = t.albumArtist == null ? "" : t.albumArtist;
        s.thumb = t.thumb;
        s.durationMs = t.durationMs;
        s.trackNo = t.trackNo;
        s.year = t.year;
        return s;
    }

    /** Fills in album details a later lookup found, without losing what we had. */
    void merge(Song o) {
        if (o.title != null && !o.title.isEmpty()) title = o.title;
        if (o.artist != null && !o.artist.isEmpty()) artist = o.artist;
        if (o.album != null && !o.album.isEmpty()) album = o.album;
        if (o.albumArtist != null && !o.albumArtist.isEmpty()) albumArtist = o.albumArtist;
        if (o.thumb != null) thumb = o.thumb;
        if (o.durationMs > 0) durationMs = o.durationMs;
        if (o.trackNo > 0) trackNo = o.trackNo;
        if (o.year > 0) year = o.year;
    }

    Map<String, Object> toJson() {
        return Json.obj("id", id, "title", title, "artist", artist, "album", album, "albumArtist", albumArtist,
                "thumb", thumb, "duration", durationMs, "track", trackNo, "year", year, "added", added, "saved", saved);
    }

    static Song fromJson(Object o) {
        Song s = new Song();
        s.id = Json.str(o, "id");
        s.title = nz(Json.str(o, "title"));
        s.artist = nz(Json.str(o, "artist"));
        s.album = nz(Json.str(o, "album"));
        s.albumArtist = nz(Json.str(o, "albumArtist"));
        s.thumb = Json.str(o, "thumb");
        s.durationMs = num(Json.at(o, "duration"));
        s.trackNo = (int) num(Json.at(o, "track"));
        s.year = (int) num(Json.at(o, "year"));
        s.added = num(Json.at(o, "added"));
        s.saved = Boolean.TRUE.equals(Json.at(o, "saved"));
        return s;
    }

    static long num(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
