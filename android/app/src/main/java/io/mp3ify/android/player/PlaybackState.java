package io.mp3ify.android.player;

/** Stable playback state exposed to UI. */
public enum PlaybackState {
    IDLE,
    BUFFERING,
    READY,
    ENDED
}
