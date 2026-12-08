package io.mp3ify.android.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import io.mp3ify.android.music.model.Track;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class QueueMathTest {
    @Test public void playNextInsertsAtFrontWhenNothingIsCurrent() {
        assertEquals(0, QueueMath.insertionIndexAfterCurrent(-1, 4));
    }

    @Test public void playNextInsertsImmediatelyAfterCurrentItem() {
        assertEquals(3, QueueMath.insertionIndexAfterCurrent(2, 5));
    }

    @Test public void playNextAppendsWhenCurrentIsLast() {
        assertEquals(3, QueueMath.insertionIndexAfterCurrent(2, 3));
    }

    @Test public void duplicateTrackIdsRemoveFirstMatchingQueueOccurrence() {
        Track first = track("a");
        Track second = track("b");
        Track repeated = track("a");
        assertEquals(0, QueueMath.firstIndexById(Arrays.asList(first, second, repeated), "a"));
        assertEquals(1, QueueMath.firstIndexById(Arrays.asList(second, repeated), "a"));
    }

    @Test public void unknownTrackIdReturnsMinusOne() {
        assertEquals(-1, QueueMath.firstIndexById(Collections.singletonList(track("a")), "missing"));
    }

    @Test public void negativeQueueSizeIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> QueueMath.insertionIndexAfterCurrent(0, -1));
    }

    private static Track track(String id) {
        Track track = new Track();
        track.id = id;
        return track;
    }
}
