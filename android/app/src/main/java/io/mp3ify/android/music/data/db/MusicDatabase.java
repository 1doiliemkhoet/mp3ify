package io.mp3ify.android.music.data.db;
import android.content.Context;
import androidx.room.*;
import io.mp3ify.android.music.data.db.dao.*;
import io.mp3ify.android.music.model.*;
@Database(entities={Track.class,Artist.class,Album.class,Playlist.class,PlaylistTrack.class,Favorite.class},version=1,exportSchema=true)
public abstract class MusicDatabase extends RoomDatabase {
 private static volatile MusicDatabase INSTANCE;
 public abstract TrackDao trackDao();
 public abstract ArtistDao artistDao();
 public abstract AlbumDao albumDao();
 public abstract PlaylistDao playlistDao();
 public abstract PlaylistTrackDao playlistTrackDao();
 public abstract FavoriteDao favoriteDao();
 public static MusicDatabase getInstance(Context context) {
  if(INSTANCE==null) synchronized(MusicDatabase.class) {
   if(INSTANCE==null) INSTANCE=Room.databaseBuilder(context.getApplicationContext(),MusicDatabase.class,"mp3ify-music.db").build();
  }
  return INSTANCE;
 }
 // Increment version and add an explicit Room Migration for every future schema change.
}