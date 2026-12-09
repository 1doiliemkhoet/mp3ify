package io.mp3ify.android.music;

import io.mp3ify.android.music.source.MusicSource;
import io.mp3ify.android.music.source.MusicSourceRegistry;
import io.mp3ify.android.music.source.MusicSourceRecord;
import io.mp3ify.android.music.source.MusicSourceManager;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import java.io.IOException;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.model.Track;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class SourceTrackIsolationTest {
    private MusicDatabase db;
    @Before public void setUp() {
        Context context=ApplicationProvider.getApplicationContext();
        db=Room.inMemoryDatabaseBuilder(context,MusicDatabase.class).allowMainThreadQueries().build();
    }
    @After public void tearDown(){if(db!=null)db.close();}
    private Track track(String id,String volume,String token) {
        Track t=new Track();t.id=id;t.mediaStoreVolume=volume;t.mediaStoreId=id.hashCode();
        t.contentUri="content://test/"+id;t.title=id;t.scanToken=token;return t;
    }
    @Test public void mediaStoreReconciliationNeverDeletesSafRows() {
        db.trackDao().upsert(track("local","external_primary","old"));
        db.trackDao().upsert(track("saf","source:saf_tree:folder","old"));
        assertEquals(1,db.trackDao().deleteNotSeenInScan("new"));
        assertNull(db.trackDao().getById("local"));
        assertNotNull(db.trackDao().getById("saf"));
    }
    @Test public void unavailableSourcePreservesPreviouslyImportedTracks() {
        Track existing=track("cached","source:removable:device-1","old");
        db.trackDao().upsert(existing);
        MusicSourceRegistry registry=new MusicSourceRegistry(ApplicationProvider.getApplicationContext());
        MusicSourceManager manager=new MusicSourceManager(ApplicationProvider.getApplicationContext(),db,registry,Runnable::run);
        MusicSource unavailable=new MusicSource() {
            public String id(){return "device-1";}
            public String type(){return "removable";}
            public String displayName(){return "USB drive";}
            public java.util.List<Track> scan(){throw new SecurityException("Device removed");}
        };
        MusicSourceManager.SyncResult result=manager.sync(unavailable).join();
        assertFalse(result.complete);
        assertTrue(result.error.contains("Device removed"));
        assertNotNull(db.trackDao().getById("cached"));
    }
    @Test public void ioFailureDuringScanPreservesPreviouslyImportedTracks() {
        Track existing=track("cached-io","source:removable:device-io","old");
        db.trackDao().upsert(existing);
        MusicSourceRegistry registry=new MusicSourceRegistry(ApplicationProvider.getApplicationContext());
        MusicSourceManager manager=new MusicSourceManager(ApplicationProvider.getApplicationContext(),db,registry,Runnable::run);
        MusicSource broken=new MusicSource() {
            public String id(){return "device-io";}
            public String type(){return "removable";}
            public String displayName(){return "USB drive";}
            public java.util.List<Track> scan() throws Exception {throw new IOException("provider read failed");}
        };
        MusicSourceManager.SyncResult result=manager.sync(broken).join();
        assertFalse(result.complete);
        assertTrue(result.error.contains("I/O error"));
        assertTrue(result.error.contains("provider read failed"));
        assertNotNull(db.trackDao().getById("cached-io"));
    }
    @Test public void sourceSyncOnlyPrunesRowsBelongingToThatSource() {
        db.trackDao().upsert(track("a","source:saf_tree:folder-a","old"));
        db.trackDao().upsert(track("b","source:saf_tree:folder-b","old"));
        assertEquals(1,db.trackDao().deleteNotSeenForSource("source:saf_tree:folder-a","new"));
        assertNull(db.trackDao().getById("a"));
        assertNotNull(db.trackDao().getById("b"));
    }
    @Test public void disconnectDeletesRowsUsingTheSameProviderNamespaceAsSync() {
        Context context=ApplicationProvider.getApplicationContext();
        MusicSourceRegistry registry=new MusicSourceRegistry(context);
        Uri uri=Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic");
        MusicSourceRecord record=registry.addFolder("Music",uri);
        String namespace=MusicSourceRegistry.namespace(record.type,record.id);
        db.trackDao().upsert(track("folder-track",namespace,"sync-token"));
        MusicSourceManager manager=new MusicSourceManager(context,db,registry,Runnable::run);
        assertTrue(manager.remove(record).join());
        assertNull(db.trackDao().getById("folder-track"));
    }
}
