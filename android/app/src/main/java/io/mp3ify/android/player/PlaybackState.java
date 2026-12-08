package io.mp3ify.android.player;

/** Observable transport state exposed to UI. */
public enum PlaybackState {
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED
}
