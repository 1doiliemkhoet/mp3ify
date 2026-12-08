package io.mp3ify.android.music.model;
import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
@Entity(tableName="albums",indices={@Index("artistId"),@Index("title")})
public class Album {
 @PrimaryKey @NonNull public String id="";
 @NonNull public String title="";
 public String artistId, artist, albumArtist;
 public int year;
 public long trackCount, updatedAt;
}