package io.mp3ify.android.music.data.db.dao;
import androidx.lifecycle.LiveData;
import androidx.room.*;
import io.mp3ify.android.music.model.Track;
import java.util.List;
@Dao public interface TrackDao {
 @Upsert void upsertAll(List<Track> tracks);
 @Upsert void upsert(Track track);
 @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE") LiveData<List<Track>> observeAll();
 @Query("SELECT * FROM tracks WHERE id=:id LIMIT 1") Track getById(String id);
 @Query("SELECT * FROM tracks WHERE albumId=:id ORDER BY trackNumber,title COLLATE NOCASE") LiveData<List<Track>> observeByAlbum(String id);
 @Query("SELECT * FROM tracks WHERE artistId=:id ORDER BY album COLLATE NOCASE,trackNumber") LiveData<List<Track>> observeByArtist(String id);
 @Query("SELECT t.* FROM tracks t INNER JOIN playlist_tracks p ON p.trackId=t.id WHERE p.playlistId=:id ORDER BY p.position") LiveData<List<Track>> observeByPlaylist(String id);
 @Query("SELECT t.* FROM tracks t INNER JOIN favorites f ON f.trackId=t.id ORDER BY f.addedAt DESC") LiveData<List<Track>> observeFavorites();
 @Query("SELECT * FROM tracks WHERE title LIKE '%'||:q||'%' OR artist LIKE '%'||:q||'%' OR album LIKE '%'||:q||'%' ORDER BY title COLLATE NOCASE LIMIT :limit") LiveData<List<Track>> search(String q,int limit);
 @Query("DELETE FROM tracks WHERE mediaStoreVolume NOT LIKE 'source:%' AND scanToken != :token") int deleteNotSeenInScan(String token);
 @Query("DELETE FROM tracks WHERE mediaStoreVolume=:volume AND scanToken != :token") int deleteNotSeenForSource(String volume,String token);
 @Query("DELETE FROM tracks WHERE mediaStoreVolume=:volume") int deleteSourceTracks(String volume);
 @Query("SELECT * FROM tracks WHERE mediaStoreVolume=:volume AND mediaStoreId=:mediaId LIMIT 1") Track findByMediaStoreKey(String volume,long mediaId);
 @Query("SELECT COUNT(*) FROM tracks") int countAll();
}