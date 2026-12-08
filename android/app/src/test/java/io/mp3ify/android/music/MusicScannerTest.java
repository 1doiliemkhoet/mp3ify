package io.mp3ify.android.music;

import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.data.scanner.MusicScanner;
import io.mp3ify.android.music.data.scanner.ScanResult;
import io.mp3ify.android.music.model.Track;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class MusicScannerTest {
    private MusicDatabase db;

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase.class)
            .allowMainThreadQueries().build();
    }

    @After public void tearDown() { db.close(); }

    @Test public void completeScanPrunesStaleTracks() {
        seed(track("stale", "external_primary", 99, "Old"));
        FakeSource source = new FakeSource(true, Arrays.asList(
            track("one", "external_primary", 1, "One"),
            track("two", "external_primary", 2, "Two"),
            track("three", "external_primary", 3, "Three")));
        ScanResult result = new MusicScanner(db, source, 2).scan();
        assertTrue(result.complete);
        assertEquals(3, result.tracksFound);
        assertEquals(1, result.tracksRemoved);
        assertNull(db.trackDao().getById("stale"));
        assertNotNull(db.trackDao().getById("one"));
        assertNotNull(db.trackDao().getById("three"));
    }

    @Test public void permissionDeniedKeepsExistingRows() {
        seed(track("existing", "external_primary", 10, "Existing"));
        ScanResult result = new MusicScanner(db,
            new FakeSource(false, Collections.emptyList()), 2).scan();
        assertFalse(result.complete);
        assertTrue(result.permissionDenied);
        assertNotNull(db.trackDao().getById("existing"));
    }

    @Test public void providerFailureBeforeFirstPageKeepsExistingRows() {
        seed(track("existing", "external_primary", 10, "Existing"));
        FakeSource source = new FakeSource(true, Collections.emptyList());
        source.failOnCall = 1;
        ScanResult result = new MusicScanner(db, source, 2).scan();
        assertFalse(result.complete);
        assertFalse(result.permissionDenied);
        assertNotNull(db.trackDao().getById("existing"));
    }

    @Test public void failureAfterSuccessfulPageDoesNotPrune() {
        seed(track("existing", "external_primary", 10, "Existing"));
        FakeSource source = new FakeSource(true, Arrays.asList(
            track("new-1", "external_primary", 1, "New 1"),
            track("new-2", "external_primary", 2, "New 2"),
            track("new-3", "external_primary", 3, "New 3")));
        source.failOnCall = 2;
        ScanResult result = new MusicScanner(db, source, 2).scan();
        assertFalse(result.complete);
        assertEquals(2, result.tracksFound);
        assertNotNull(db.trackDao().getById("existing"));
        assertNotNull(db.trackDao().getById("new-1"));
    }

    @Test public void paginationHasNoOmissionsOrDuplicatesAcrossPageBoundaries() {
        List<Track> rows = new ArrayList<>();
        for (int i = 1; i <= 7; i++) rows.add(track("id-" + i, "external_primary", i, "Song " + i));
        FakeSource source = new FakeSource(true, rows);
        ScanResult result = new MusicScanner(db, source, 3).scan();
        assertTrue(result.complete);
        assertEquals(7, result.tracksFound);
        assertEquals(7, db.trackDao().countAll());
        assertEquals(3, source.calls);
    }

    @Test public void mergedExternalVolumePagingKeepsSameMediaIdFromDifferentVolumes() {
        FakeSource source = new FakeSource(true, Arrays.asList(
            track("primary-7", "external_primary", 7, "Primary"),
            track("sd-7", "ABCD-1234", 7, "SD card"),
            track("primary-8", "external_primary", 8, "Primary 8")));
        ScanResult result = new MusicScanner(db, source, 2).scan();
        assertTrue(result.complete);
        assertEquals(3, result.tracksFound);
        assertNotNull(db.trackDao().getById("primary-7"));
        assertNotNull(db.trackDao().getById("sd-7"));
        assertNotNull(db.trackDao().getById("primary-8"));
    }

    private void seed(Track track) { db.trackDao().upsert(track); }

    private static Track track(String id, String volume, long mediaId, String title) {
        Track track = new Track();
        track.id = id;
        track.mediaStoreVolume = volume;
        track.mediaStoreId = mediaId;
        track.contentUri = "content://media/" + volume + "/audio/" + mediaId;
        track.title = title;
        track.scanToken = "previous-scan";
        return track;
    }

    private static final class FakeSource implements MusicScanner.PageSource {
        final boolean permission;
        final List<Track> rows;
        int calls;
        int failOnCall = -1;

        FakeSource(boolean permission, List<Track> rows) {
            this.permission = permission;
            this.rows = new ArrayList<>(rows);
            this.rows.sort(Comparator.comparingLong((Track t) -> t.mediaStoreId)
                .thenComparing(t -> t.mediaStoreVolume));
        }

        @Override public boolean hasReadPermission() { return permission; }

        @Override public List<Track> readPage(long afterId, String afterVolume, int limit) {
            calls++;
            if (calls == failOnCall) throw new IllegalStateException("simulated provider failure");
            List<Track> page = new ArrayList<>();
            for (Track row : rows) {
                int order = Long.compare(row.mediaStoreId, afterId);
                if (order > 0 || (order == 0 && row.mediaStoreVolume.compareTo(afterVolume) > 0)) {
                    page.add(row);
                    if (page.size() == limit) break;
                }
            }
            return page;
        }
    }
}