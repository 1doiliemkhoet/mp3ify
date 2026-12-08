package io.mp3ify.android.music.model;
import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
@Entity(tableName="favorites",primaryKeys={"trackId"},
 foreignKeys=@ForeignKey(entity=Track.class,parentColumns="id",childColumns="trackId",onDelete=ForeignKey.CASCADE),
 indices={@Index("addedAt")})
public class Favorite {
 @NonNull public String trackId="";
 public long addedAt;
}