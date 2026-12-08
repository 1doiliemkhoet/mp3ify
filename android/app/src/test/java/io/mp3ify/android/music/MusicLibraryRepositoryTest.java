package io.mp3ify.android.music;
import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.data.repository.MusicLibraryRepositoryImpl;
import io.mp3ify.android.music.model.Track;
import io.mp3ify.android.music.model.PlaylistTrack;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
public class MusicLibraryRepositoryTest {
 private MusicDatabase db;private MusicLibraryRepositoryImpl repository;
 @Before public void setUp(){
  Context context= ApplicationProvider.getApplicationContext();
  db=Room.inMemoryDatabaseBuilder(context,MusicDatabase.class).allowMainThreadQueries().build();
  Executor direct=Runnable::run;repository=new MusicLibraryRepositoryImpl(db,direct);
 }
 @After public void tearDown(){db.close();}
 private Track track(String id,String title){Track t=new Track();t.id=id;t.title=title;t.contentUri="content://media/external/audio/media/"+id;t.mediaStoreVolume="external";t.scanToken="test";return t;}
 @Test public void upsertUsesStableTrackIdWithoutDuplicates(){
  db.trackDao().upsert(track("stable-1","First"));db.trackDao().upsert(track("stable-1","Updated"));
  assertEquals("Updated",db.trackDao().getById("stable-1").title);
 }
 @Test public void playlistCrudAndOrderingArePersistentInDatabase()throws Exception{
  db.trackDao().upsertAll(Arrays.asList(track("a","A"),track("b","B"),track("c","C")));
  String playlist=repository.createPlaylist("My mix").get();
  repository.addTrackToPlaylist(playlist,"a").get();repository.addTrackToPlaylist(playlist,"b").get();repository.addTrackToPlaylist(playlist,"c").get();
  repository.reorderPlaylist(playlist,Arrays.asList("c","a","b")).get();
  List<PlaylistTrack> rows=db.playlistTrackDao().getForPlaylist(playlist);
  assertEquals("c",rows.get(0).trackId);assertEquals("a",rows.get(1).trackId);assertEquals("b",rows.get(2).trackId);
  repository.renamePlaylist(playlist,"Renamed").get();assertEquals("Renamed",db.playlistDao().getById(playlist).name);
  repository.removeTrackFromPlaylist(playlist,"a").get();assertEquals(2,db.playlistTrackDao().getForPlaylist(playlist).size());
  repository.deletePlaylist(playlist).get();assertNull(db.playlistDao().getById(playlist));
 }
 @Test public void favoriteCanBeAddedAndRemoved()throws Exception{
  db.trackDao().upsert(track("fav","Favorite track"));
  repository.setFavorite("fav",true).get();assertTrue(repository.isFavorite("fav").get());
  repository.setFavorite("fav",false).get();assertFalse(repository.isFavorite("fav").get());
 }
 @Test public void playlistRejectsDuplicateOrIncompleteReorder()throws Exception{
  db.trackDao().upsertAll(Arrays.asList(track("a","A"),track("b","B")));
  String playlist=repository.createPlaylist("Mix").get();repository.addTrackToPlaylist(playlist,"a").get();repository.addTrackToPlaylist(playlist,"b").get();
  try{repository.reorderPlaylist(playlist,Arrays.asList("a","a")).get();fail("Expected invalid order");}
  catch(java.util.concurrent.ExecutionException expected){assertTrue(expected.getCause() instanceof IllegalArgumentException);}
 }
}