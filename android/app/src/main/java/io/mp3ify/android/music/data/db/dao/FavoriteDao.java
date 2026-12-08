package io.mp3ify.android.music.data.db.dao;
import androidx.room.*;
import io.mp3ify.android.music.model.Favorite;
@Dao public interface FavoriteDao {
 @Insert(onConflict=OnConflictStrategy.REPLACE) void add(Favorite item);
 @Query("DELETE FROM favorites WHERE trackId=:id") int remove(String id);
 @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE trackId=:id)") boolean isFavorite(String id);
}