package io.mp3ify.android.music.data.db.dao;
import androidx.room.*;
import io.mp3ify.android.music.model.PlaylistTrack;
import java.util.List;
@Dao public interface PlaylistTrackDao {
 @Insert(onConflict=OnConflictStrategy.IGNORE) long add(PlaylistTrack item);
 @Query("DELETE FROM playlist_tracks WHERE playlistId=:playlistId AND trackId=:trackId") int remove(String playlistId,String trackId);
 @Query("SELECT * FROM playlist_tracks WHERE playlistId=:id ORDER BY position") List<PlaylistTrack> getForPlaylist(String id);
 @Query("UPDATE playlist_tracks SET position=:position WHERE playlistId=:playlistId AND trackId=:trackId") int updatePosition(String playlistId,String trackId,int position);
 @Query("SELECT COALESCE(MAX(position),-1)+1 FROM playlist_tracks WHERE playlistId=:id") int nextPosition(String id);
 @Query("UPDATE playlists SET updatedAt=:time WHERE id=:id") void touchPlaylist(String id,long time);
}