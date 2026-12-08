package io.mp3ify.android.music.model;
import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
@Entity(tableName="tracks", indices={@Index("mediaStoreId"),@Index("albumId"),@Index("artistId"),@Index("title"),@Index("scanToken")})
public class Track {
 @PrimaryKey @NonNull public String id="";
 @NonNull public String mediaStoreVolume="";
 public long mediaStoreId;
 @NonNull public String contentUri="";
 @NonNull public String title="";
 public String artistId, artist, albumId, album, albumArtist;
 public long durationMs, fileSize, dateModified, dateAdded;
 public String mimeType;
 public int trackNumber, year;
 @NonNull public String scanToken="";
}