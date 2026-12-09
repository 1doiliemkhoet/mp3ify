package io.mp3ify.android.music.source;

import io.mp3ify.android.music.model.Track;
import java.util.List;

/** A user-authorized provider of playable audio tracks. */
public interface MusicSource {
    String id();
    String type();
    String displayName();
    List<Track> scan() throws Exception;
}
