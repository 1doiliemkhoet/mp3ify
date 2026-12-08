package io.mp3ify.android.music.data.db.dao;
import androidx.lifecycle.LiveData;
import androidx.room.*;
import io.mp3ify.android.music.model.Playlist;
import java.util.List;
@Dao public interface PlaylistDao {
 @Insert(onConflict=OnConflictStrategy.ABORT) void insert(Playlist item);
 @Query("UPDATE playlists SET name=:name,updatedAt=:time WHERE id=:id") int rename(String id,String name,long time);
 @Query("DELETE FROM playlists WHERE id=:id") int delete(String id);
 @Query("SELECT * FROM playlists ORDER BY updatedAt DESC,name COLLATE NOCASE") LiveData<List<Playlist>> observeAll();
 @Query("SELECT * FROM playlists WHERE id=:id LIMIT 1") Playlist getById(String id);
}