package io.mp3ify.android.music.data.scanner;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import androidx.core.content.ContextCompat;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.model.Album;
import io.mp3ify.android.music.model.Artist;
import io.mp3ify.android.music.model.Track;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** MediaStore scanner. All scan work must run on a worker thread. */
public class MusicScanner {
    static final int DEFAULT_PAGE_SIZE = 250;
    private static final String[] COLUMNS = {
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ARTIST_ID,
        MediaStore.Audio.Media.ALBUM_ARTIST, MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.SIZE,
        MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
        MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.DATE_ADDED,
        MediaStore.MediaColumns.VOLUME_NAME
    };

    interface PageSource {
        boolean hasReadPermission();
        List<Track> readPage(long afterId, String afterVolume, int limit) throws Exception;
    }

    private final MusicDatabase db;
    private final PageSource source;
    private final int pageSize;

    public MusicScanner(Context context, MusicDatabase db) {
        Context app = context.getApplicationContext();
        this.db = db;
        this.pageSize = DEFAULT_PAGE_SIZE;
        this.source = new ResolverPageSource(app);
    }

    // Package-private seam for deterministic scanner regression tests.
    MusicScanner(MusicDatabase db, PageSource source, int pageSize) {
        if (pageSize < 1) throw new IllegalArgumentException("pageSize must be positive");
        this.db = db;
        this.source = source;
        this.pageSize = pageSize;
    }

    public static String requiredReadPermission() {
        return Build.VERSION.SDK_INT >= 33
            ? Manifest.permission.READ_MEDIA_AUDIO
            : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    public boolean hasReadPermission() {
        return source.hasReadPermission();
    }

    /** Old rows are pruned only after every page has been read and committed successfully. */
    public ScanResult scan() {
        if (!source.hasReadPermission()) {
            return new ScanResult(false, true, 0, 0, "Audio read permission denied");
        }

        String token = UUID.randomUUID().toString();
        int found = 0;
        long afterId = -1;
        String afterVolume = "";
        Set<String> seen = new LinkedHashSet<>();
        try {
            while (true) {
                List<Track> tracks = source.readPage(afterId, afterVolume, pageSize);
                if (tracks == null) throw new IllegalStateException("MediaStore returned a null page");
                if (tracks.isEmpty()) break;

                Map<String, Artist> artists = new LinkedHashMap<>();
                Map<String, Album> albums = new LinkedHashMap<>();
                long nextId = afterId;
                String nextVolume = afterVolume;
                List<Track> uniqueTracks = new ArrayList<>();

                for (Track track : tracks) {
                    if (track == null || track.id == null || track.id.isEmpty()
                            || track.mediaStoreVolume == null || track.mediaStoreVolume.isEmpty()) {
                        throw new IllegalStateException("MediaStore returned a row without stable identity");
                    }
                    int order = Long.compare(track.mediaStoreId, nextId);
                    if (order < 0 || (order == 0 && track.mediaStoreVolume.compareTo(nextVolume) <= 0)) {
                        throw new IllegalStateException("MediaStore pagination did not advance");
                    }
                    nextId = track.mediaStoreId;
                    nextVolume = track.mediaStoreVolume;
                    if (!seen.add(track.id)) continue;

                    track.scanToken = token;
                    uniqueTracks.add(track);
                    if (track.artist != null && !track.artist.trim().isEmpty()) {
                        track.artistId = hash("artist:" + track.artist.trim().toLowerCase(Locale.ROOT));
                        Artist artist = new Artist();
                        artist.id = track.artistId;
                        artist.name = track.artist.trim();
                        artist.updatedAt = System.currentTimeMillis();
                        artists.put(artist.id, artist);
                    }
                    if (track.album != null && !track.album.trim().isEmpty()) {
                        track.albumId = hash("album:" + track.mediaStoreVolume + ":" + track.albumId);
                        Album album = new Album();
                        album.id = track.albumId;
                        album.title = track.album.trim();
                        album.artistId = track.artistId;
                        album.artist = track.artist;
                        album.albumArtist = track.albumArtist;
                        album.year = track.year;
                        album.updatedAt = System.currentTimeMillis();
                        albums.put(album.id, album);
                    }
                }

                if (!uniqueTracks.isEmpty()) {
                    db.runInTransaction(() -> {
                        db.artistDao().upsertAll(new ArrayList<>(artists.values()));
                        db.albumDao().upsertAll(new ArrayList<>(albums.values()));
                        db.trackDao().upsertAll(uniqueTracks);
                    });
                    found += uniqueTracks.size();
                }

                afterId = nextId;
                afterVolume = nextVolume;
                if (tracks.size() < pageSize) break;
            }

            final int[] removed = {0};
            db.runInTransaction(() -> {
                removed[0] = db.trackDao().deleteNotSeenInScan(token);
                db.albumDao().deleteUnused();
                db.artistDao().deleteUnused();
            });
            return new ScanResult(true, false, found, removed[0], null);
        } catch (SecurityException e) {
            return new ScanResult(false, true, found, 0, e.getMessage());
        } catch (Exception e) {
            return new ScanResult(false, false, found, 0, e.getMessage());
        }
    }

    private static final class ResolverPageSource implements PageSource {
        private final Context context;
        ResolverPageSource(Context context) { this.context = context; }

        @Override public boolean hasReadPermission() {
            return ContextCompat.checkSelfPermission(context, requiredReadPermission())
                == PackageManager.PERMISSION_GRANTED;
        }

        @Override public List<Track> readPage(long afterId, String afterVolume, int limit) {
            Uri collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
            Bundle args = new Bundle();
            args.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                MediaStore.Audio.Media._ID + " ASC, " + MediaStore.MediaColumns.VOLUME_NAME + " ASC");
            args.putInt(ContentResolver.QUERY_ARG_LIMIT, limit);
            args.putString(ContentResolver.QUERY_ARG_SQL_SELECTION,
                "((" + MediaStore.Audio.Media._ID + " > ?) OR (" + MediaStore.Audio.Media._ID
                    + " = ? AND " + MediaStore.MediaColumns.VOLUME_NAME + " > ?)) AND "
                    + MediaStore.Audio.Media.IS_MUSIC + " != 0");
            args.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                new String[]{Long.toString(afterId), Long.toString(afterId), afterVolume});

            List<Track> result = new ArrayList<>();
            try (Cursor cursor = context.getContentResolver().query(collection, COLUMNS, args, null)) {
                if (cursor == null) throw new IllegalStateException("MediaStore returned null cursor");
                if (!cursor.moveToFirst()) return result;
                do {
                    long mediaId = number(cursor, MediaStore.Audio.Media._ID);
                    String volume = string(cursor, MediaStore.MediaColumns.VOLUME_NAME);
                    if (volume == null || volume.isEmpty()) volume = "external";

                    Track track = new Track();
                    track.mediaStoreVolume = volume;
                    track.mediaStoreId = mediaId;
                    track.id = hash("track:" + volume + ":" + mediaId);
                    Uri item = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), mediaId);
                    track.contentUri = item.toString();
                    track.title = nonEmpty(string(cursor, MediaStore.Audio.Media.TITLE), "Unknown title");
                    track.artist = string(cursor, MediaStore.Audio.Media.ARTIST);
                    track.album = string(cursor, MediaStore.Audio.Media.ALBUM);
                    track.albumArtist = string(cursor, MediaStore.Audio.Media.ALBUM_ARTIST);
                    track.durationMs = number(cursor, MediaStore.Audio.Media.DURATION);
                    track.mimeType = string(cursor, MediaStore.Audio.Media.MIME_TYPE);
                    track.fileSize = number(cursor, MediaStore.Audio.Media.SIZE);
                    track.trackNumber = (int) number(cursor, MediaStore.Audio.Media.TRACK);
                    track.year = (int) number(cursor, MediaStore.Audio.Media.YEAR);
                    track.dateModified = number(cursor, MediaStore.Audio.Media.DATE_MODIFIED);
                    track.dateAdded = number(cursor, MediaStore.Audio.Media.DATE_ADDED);
                    // Keep the raw MediaStore album ID for the volume-scoped stable album key.
                    track.albumId = Long.toString(number(cursor, MediaStore.Audio.Media.ALBUM_ID));
                    result.add(track);
                } while (cursor.moveToNext());
            }
            return result;
        }
    }

    private static String string(Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index < 0 || cursor.isNull(index) ? null : cursor.getString(index);
    }

    private static long number(Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index < 0 || cursor.isNull(index) ? 0 : cursor.getLong(index);
    }

    private static String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    private static String hash(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b));
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}