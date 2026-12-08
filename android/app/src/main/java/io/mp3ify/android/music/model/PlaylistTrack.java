package io.mp3ify.android.music.model;
import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
@Entity(tableName="playlist_tracks",primaryKeys={"playlistId","trackId"},
 foreignKeys={@ForeignKey(entity=Playlist.class,parentColumns="id",childColumns="playlistId",onDelete=ForeignKey.CASCADE),
 @ForeignKey(entity=Track.class,parentColumns="id",childColumns="trackId",onDelete=ForeignKey.CASCADE)},
 indices={@Index("trackId"),@Index(value={"playlistId","position"})})
public class PlaylistTrack {
 @NonNull public String playlistId="";
 @NonNull public String trackId="";
 public int position;
 public long addedAt;
}