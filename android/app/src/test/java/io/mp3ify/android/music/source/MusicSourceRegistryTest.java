package io.mp3ify.android.music;

import io.mp3ify.android.music.source.MusicSourceRegistry;
import io.mp3ify.android.music.source.MusicSourceRecord;

import static org.junit.Assert.*;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class MusicSourceRegistryTest {
    @Test public void sameFolderHasStableUniqueIdAndCanBeRemoved() {
        Context context=ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("music_sources_v1",Context.MODE_PRIVATE).edit().clear().commit();
        MusicSourceRegistry registry=new MusicSourceRegistry(context);
        Uri uri=Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic");
        MusicSourceRecord first=registry.addFolder("Music",uri);
        MusicSourceRecord second=registry.addFolder("Music",uri);
        assertEquals(first.id,second.id);
        assertEquals(1,registry.all().size());
        assertTrue(registry.remove(first.id));
        assertTrue(registry.all().isEmpty());
    }
    @Test public void trackIdsAreStableAndNamespaceIsSourceScoped() {
        String a=MusicSourceRegistry.trackId("content://provider/document/1");
        assertEquals(a,MusicSourceRegistry.trackId("content://provider/document/1"));
        assertNotEquals(a,MusicSourceRegistry.trackId("content://provider/document/2"));
        assertTrue(MusicSourceRegistry.volume("abc").startsWith("source:saf_tree:"));
    }
}
