package io.mp3ify.android.music.model;
import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;
@Entity(tableName="artists")
public class Artist {
 @PrimaryKey @NonNull public String id="";
 @NonNull public String name="";
 public long updatedAt;
}