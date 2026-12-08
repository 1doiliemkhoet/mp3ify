package io.mp3ify.android.music;
import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.data.repository.MusicLibraryRepositoryImpl;
import io.mp3ify.android.music.model.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.util.*;
import java.util.concurrent.Executor;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
public class MusicLibraryRepositoryTest {
 private MusicDatabase db;private MusicLibraryRepositoryImpl repository;
 @Before public void setUp(){Context c=ApplicationProvider.getApplicationContext();db=Room.inMemoryDatabaseBuilder(c,MusicDatabase.class).allowMainThreadQueries().build();Executor direct=Runnable::run;repository=new MusicLibraryRepositoryImpl(db,direct);}
 @After public void tearDown(){db.close();}
 private Track track(String id,String title){Track t=new Track();t.id=id;t.title=title;t.contentUri="content://media/external/audio/media/"+id;t.mediaStoreVolume="external";t.scanToken="test";return t;}
 @Test public void upsertUsesStableTrackIdWithoutDuplicates(){db.trackDao().upsert(track("stable-1","First"));db.trackDao().upsert(track("stable-1","Updated"));assertEquals("Updated",db.trackDao().getById("stable-1").title);}
 @Test public void rescanUpsertPreservesPlaylistAndFavoriteRelations()throws Exception{
  Track t=track("stable","Song");db.trackDao().upsert(t);String playlist=repository.createPlaylist("Mix").get();repository.addTrackToPlaylist(playlist,"stable").get();repository.setFavorite("stable",true).get();
  Track refreshed=track("stable","Song refreshed");refreshed.scanToken="next-scan";db.trackDao().upsert(refreshed);
  assertEquals(1,db.playlistTrackDao().getForPlaylist(playlist).size());assertTrue(repository.isFavorite("stable").get());
 }
 @Test public void playlistCrudAndOrderingArePersistentInDatabase()throws Exception{
  db.trackDao().upsertAll(Arrays.asList(track("a","A"),track("b","B"),track("c","C")));String id=repository.createPlaylist("My mix").get();
  repository.addTrackToPlaylist(id,"a").get();repository.addTrackToPlaylist(id,"b").get();repository.addTrackToPlaylist(id,"c").get();repository.reorderPlaylist(id,Arrays.asList("c","a","b")).get();
  List<PlaylistTrack> rows=db.playlistTrackDao().getForPlaylist(id);assertEquals("c",rows.get(0).trackId);assertEquals("a",rows.get(1).trackId);assertEquals("b",rows.get(2).trackId);
  repository.renamePlaylist(id,"Renamed").get();assertEquals("Renamed",db.playlistDao().getById(id).name);repository.removeTrackFromPlaylist(id,"a").get();assertEquals(2,db.playlistTrackDao().getForPlaylist(id).size());repository.deletePlaylist(id).get();assertNull(db.playlistDao().getById(id));
 }
 @Test public void favoriteCanBeAddedAndRemoved()throws Exception{db.trackDao().upsert(track("fav","Favorite track"));repository.setFavorite("fav",true).get();assertTrue(repository.isFavorite("fav").get());repository.setFavorite("fav",false).get();assertFalse(repository.isFavorite("fav").get());}
 @Test public void playlistRejectsDuplicateOrIncompleteReorder()throws Exception{
  db.trackDao().upsertAll(Arrays.asList(track("a","A"),track("b","B")));String id=repository.createPlaylist("Mix").get();repository.addTrackToPlaylist(id,"a").get();repository.addTrackToPlaylist(id,"b").get();
  try{repository.reorderPlaylist(id,Arrays.asList("a","a")).get();fail("Expected invalid order");}catch(java.util.concurrent.ExecutionException e){assertTrue(e.getCause() instanceof IllegalArgumentException);}
 }
 @Test public void databaseRetainsLibraryAfterCloseAndReopen(){
  Context context=ApplicationProvider.getApplicationContext();String name="music-library-persistence-test.db";context.deleteDatabase(name);
  MusicDatabase first=Room.databaseBuilder(context,MusicDatabase.class,name).allowMainThreadQueries().build();first.trackDao().upsert(track("persisted","Persistent song"));first.close();
  MusicDatabase reopened=Room.databaseBuilder(context,MusicDatabase.class,name).allowMainThreadQueries().build();
  assertEquals("Persistent song",reopened.trackDao().getById("persisted").title);reopened.close();context.deleteDatabase(name);
 }
}