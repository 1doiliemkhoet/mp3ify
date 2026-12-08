package io.mp3ify.android.music.data.db.dao;
import androidx.lifecycle.LiveData;
import androidx.room.*;
import io.mp3ify.android.music.model.Album;
import java.util.List;
@Dao public interface AlbumDao {
 @Insert(onConflict=OnConflictStrategy.REPLACE) void upsertAll(List<Album> items);
 @Query("SELECT * FROM albums ORDER BY title COLLATE NOCASE") LiveData<List<Album>> observeAll();
 @Query("SELECT * FROM albums WHERE id=:id LIMIT 1") Album getById(String id);
 @Query("DELETE FROM albums WHERE id NOT IN (SELECT DISTINCT albumId FROM tracks WHERE albumId IS NOT NULL)") void deleteUnused();
}