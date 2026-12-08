package io.mp3ify.android.music.data.db.dao;
import androidx.lifecycle.LiveData;
import androidx.room.*;
import io.mp3ify.android.music.model.Artist;
import java.util.List;
@Dao public interface ArtistDao {
 @Insert(onConflict=OnConflictStrategy.REPLACE) void upsertAll(List<Artist> items);
 @Query("SELECT * FROM artists ORDER BY name COLLATE NOCASE") LiveData<List<Artist>> observeAll();
 @Query("SELECT * FROM artists WHERE id=:id LIMIT 1") Artist getById(String id);
 @Query("SELECT * FROM artists WHERE id IN (SELECT DISTINCT artistId FROM tracks WHERE artistId IS NOT NULL) ORDER BY name COLLATE NOCASE") LiveData<List<Artist>> observeWithTracks();
 @Query("DELETE FROM artists WHERE id NOT IN (SELECT DISTINCT artistId FROM tracks WHERE artistId IS NOT NULL)") void deleteUnused();
}