package io.mp3ify.android.player;

import io.mp3ify.android.music.model.Track;
import java.util.List;

/** Pure queue index operations shared with unit tests. */
final class QueueMath {
    private QueueMath() {}

    static int insertionIndexAfterCurrent(int currentIndex, int queueSize) {
        if (queueSize < 0) throw new IllegalArgumentException("queueSize must be >= 0");
        if (currentIndex < 0) return 0;
        return Math.min(currentIndex + 1, queueSize);
    }

    static int firstIndexById(List<Track> tracks, String trackId) {
        if (tracks == null || trackId == null) return -1;
        for (int i = 0; i < tracks.size(); i++) {
            Track track = tracks.get(i);
            if (track != null && trackId.equals(track.id)) return i;
        }
        return -1;
    }
}
