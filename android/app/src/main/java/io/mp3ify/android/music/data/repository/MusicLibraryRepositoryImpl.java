package io.mp3ify.android.music.data.repository;
import androidx.lifecycle.LiveData;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.model.*;
import io.mp3ify.android.music.repository.MusicLibraryRepository;
import java.util.*;
import java.util.concurrent.*;
public class MusicLibraryRepositoryImpl implements MusicLibraryRepository {
 private final MusicDatabase db;private final Executor executor;
 public MusicLibraryRepositoryImpl(MusicDatabase db){this(db,Executors.newSingleThreadExecutor());}
 public MusicLibraryRepositoryImpl(MusicDatabase db,Executor executor){this.db=db;this.executor=executor;}
 public LiveData<List<Track>> observeTracks(){return db.trackDao().observeAll();}
 public LiveData<List<Track>> observeTracksByAlbum(String id){return db.trackDao().observeByAlbum(id);}
 public LiveData<List<Track>> observeTracksByArtist(String id){return db.trackDao().observeByArtist(id);}
 public LiveData<List<Track>> observeTracksByPlaylist(String id){return db.trackDao().observeByPlaylist(id);}
 public LiveData<List<Track>> observeFavorites(){return db.trackDao().observeFavorites();}
 public LiveData<List<Track>> searchTracks(String q,int limit){return db.trackDao().search(q==null?"":q.trim(),Math.max(1,limit));}
 public LiveData<List<Album>> observeAlbums(){return db.albumDao().observeAll();}
 public LiveData<List<Artist>> observeArtists(){return db.artistDao().observeWithTracks();}
 public LiveData<List<Playlist>> observePlaylists(){return db.playlistDao().observeAll();}
 public CompletableFuture<Track> getTrackById(String id){return CompletableFuture.supplyAsync(()->db.trackDao().getById(id),executor);}
 public CompletableFuture<Album> getAlbumById(String id){return CompletableFuture.supplyAsync(()->db.albumDao().getById(id),executor);}
 public CompletableFuture<Artist> getArtistById(String id){return CompletableFuture.supplyAsync(()->db.artistDao().getById(id),executor);}
 public CompletableFuture<String> createPlaylist(String name){return CompletableFuture.supplyAsync(()->{Playlist p=new Playlist();p.id=UUID.randomUUID().toString();p.name=requireName(name);p.createdAt=p.updatedAt=System.currentTimeMillis();db.playlistDao().insert(p);return p.id;},executor);}
 public CompletableFuture<Void> renamePlaylist(String id,String name){return CompletableFuture.runAsync(()->{if(db.playlistDao().rename(id,requireName(name),System.currentTimeMillis())==0)throw new IllegalArgumentException("Playlist not found: "+id);},executor);}
 public CompletableFuture<Void> deletePlaylist(String id){return CompletableFuture.runAsync(()->db.playlistDao().delete(id),executor);}
 public CompletableFuture<Void> addTrackToPlaylist(String playlistId,String trackId){return CompletableFuture.runAsync(()->db.runInTransaction(()->{
  if(db.playlistDao().getById(playlistId)==null)throw new IllegalArgumentException("Playlist not found");if(db.trackDao().getById(trackId)==null)throw new IllegalArgumentException("Track not found");
  PlaylistTrack p=new PlaylistTrack();p.playlistId=playlistId;p.trackId=trackId;p.position=db.playlistTrackDao().nextPosition(playlistId);p.addedAt=System.currentTimeMillis();db.playlistTrackDao().add(p);db.playlistTrackDao().touchPlaylist(playlistId,System.currentTimeMillis());
 }),executor);}
 public CompletableFuture<Void> removeTrackFromPlaylist(String playlistId,String trackId){return CompletableFuture.runAsync(()->db.runInTransaction(()->{db.playlistTrackDao().remove(playlistId,trackId);normalize(playlistId);db.playlistTrackDao().touchPlaylist(playlistId,System.currentTimeMillis());}),executor);}
 public CompletableFuture<Void> reorderPlaylist(String playlistId,List<String> ids){return CompletableFuture.runAsync(()->db.runInTransaction(()->{
  List<PlaylistTrack> rows=db.playlistTrackDao().getForPlaylist(playlistId);if(rows.size()!=ids.size())throw new IllegalArgumentException("Order must include every playlist track");
  Set<String> expected=new HashSet<>();for(PlaylistTrack p:rows)expected.add(p.trackId);Set<String> actual=new HashSet<>(ids);
  if(actual.size()!=ids.size()||!expected.equals(actual))throw new IllegalArgumentException("Order contains missing or duplicate track IDs");
  for(int i=0;i<ids.size();i++)db.playlistTrackDao().updatePosition(playlistId,ids.get(i),i);db.playlistTrackDao().touchPlaylist(playlistId,System.currentTimeMillis());
 }),executor);}
 private void normalize(String id){List<PlaylistTrack> rows=db.playlistTrackDao().getForPlaylist(id);for(int i=0;i<rows.size();i++)db.playlistTrackDao().updatePosition(id,rows.get(i).trackId,i);}
 public CompletableFuture<Void> setFavorite(String id,boolean favorite){return CompletableFuture.runAsync(()->{if(db.trackDao().getById(id)==null)throw new IllegalArgumentException("Track not found");if(favorite){Favorite f=new Favorite();f.trackId=id;f.addedAt=System.currentTimeMillis();db.favoriteDao().add(f);}else db.favoriteDao().remove(id);},executor);}
 public CompletableFuture<Boolean> isFavorite(String id){return CompletableFuture.supplyAsync(()->db.favoriteDao().isFavorite(id),executor);}
 private static String requireName(String name){String s=name==null?"":name.trim();if(s.isEmpty())throw new IllegalArgumentException("Playlist name must not be empty");return s;}
}