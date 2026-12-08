package io.mp3ify.android.player;

import android.content.ComponentName;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import io.mp3ify.android.music.model.Track;
import io.mp3ify.android.music.repository.MusicLibraryRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Public Android playback facade for Chat 03.
 *
 * Construct once per application/UI owner with {@link #connect(Context, MusicLibraryRepository)}.
 * All player commands are serialized on the main looper; the actual ExoPlayer and
 * MediaSession are owned by PlaybackService. Queue state is runtime-only and uses
 * the Music Library Track.id as identity.
 */
public final class PlayerEngine implements AutoCloseable {
    private static final long POSITION_REFRESH_MS = 500L;

    private final Context appContext;
    private final MusicLibraryRepository library;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Executor mainExecutor;
    private final List<Track> queueTracks = new ArrayList<>();
    private final Map<String, Track> tracksById = new HashMap<>();
    private final MutableLiveData<Track> currentTrack = new MutableLiveData<>();
    private final MutableLiveData<PlaybackState> playbackState =
            new MutableLiveData<>(PlaybackState.IDLE);
    private final MutableLiveData<Long> currentPosition = new MutableLiveData<>(0L);
    private final MutableLiveData<Long> duration = new MutableLiveData<>(0L);
    private final MutableLiveData<List<Track>> queue =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> currentQueueIndex = new MutableLiveData<>(-1);
    private final MutableLiveData<Boolean> shuffleEnabled = new MutableLiveData<>(false);
    private final MutableLiveData<RepeatMode> repeatMode = new MutableLiveData<>(RepeatMode.OFF);
    private final MutableLiveData<String> playbackError = new MutableLiveData<>();

    private final ListenableFuture<MediaController> controllerFuture;
    @Nullable private MediaController controller;
    private int requestedCurrentIndex = -1;
    @Nullable private String restoreShuffleAfterTrackId;
    private volatile boolean closed;

    private final Player.Listener listener = new Player.Listener() {
        @Override public void onPlaybackStateChanged(int state) {
            updatePlaybackState();
            if (state == Player.STATE_READY) playbackError.setValue(null);
            refreshSnapshot();
        }

        @Override public void onIsPlayingChanged(boolean isPlaying) {
            updatePlaybackState();
            if (isPlaying) {
                mainHandler.removeCallbacks(positionTicker);
                mainHandler.post(positionTicker);
            } else {
                mainHandler.removeCallbacks(positionTicker);
                refreshSnapshot();
            }
        }

        @Override public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
            restoreShuffleAfterPlayNext();
            refreshSnapshot();
        }

        @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline, int reason) {
            syncQueueFromController();
            refreshSnapshot();
        }

        @Override public void onPlayerError(@NonNull PlaybackException error) {
            playbackError.setValue(error.getErrorCodeName() + ": " + error.getMessage());
            restoreShuffleAfterPlayNext();
            refreshSnapshot();
        }
    };

    private final Runnable positionTicker = new Runnable() {
        @Override public void run() {
            if (closed) return;
            refreshSnapshot();
            if (controller != null && controller.isPlaying()) {
                mainHandler.postDelayed(this, POSITION_REFRESH_MS);
            }
        }
    };

    private PlayerEngine(@NonNull Context context, @NonNull MusicLibraryRepository repository) {
        appContext = context.getApplicationContext();
        library = repository;
        mainExecutor = ContextCompat.getMainExecutor(appContext);
        SessionToken token = new SessionToken(appContext,
                new ComponentName(appContext, PlaybackService.class));
        controllerFuture = new MediaController.Builder(appContext, token).buildAsync();
        controllerFuture.addListener(() -> {
            if (closed) return;
            try {
                controller = controllerFuture.get();
                controller.addListener(listener);
                syncQueueFromController();
                refreshSnapshot();
                if (controller.isPlaying()) mainHandler.post(positionTicker);
            } catch (Exception error) {
                playbackError.postValue("Unable to connect playback service: " + error.getMessage());
            }
        }, mainExecutor);
    }

    public static PlayerEngine connect(@NonNull Context context,
                                       @NonNull MusicLibraryRepository repository) {
        return new PlayerEngine(context, repository);
    }

    public LiveData<Track> currentTrack() { return currentTrack; }
    public LiveData<PlaybackState> playbackState() { return playbackState; }
    public LiveData<Long> currentPosition() { return currentPosition; }
    public LiveData<Long> duration() { return duration; }
    public LiveData<List<Track>> queue() { return queue; }
    public LiveData<Integer> currentQueueIndex() { return currentQueueIndex; }
    public LiveData<Boolean> shuffleEnabled() { return shuffleEnabled; }
    public LiveData<RepeatMode> repeatMode() { return repeatMode; }
    public LiveData<String> playbackError() { return playbackError; }

    /** Resolve an existing library identity through the canonical repository, then play it. */
    public CompletableFuture<Void> playTrackById(@NonNull String trackId) {
        return library.getTrackById(trackId).thenAccept(track -> {
            if (track == null) throw new IllegalArgumentException("Track not found: " + trackId);
            play(track);
        });
    }

    public void play(@NonNull Track track) {
        playQueue(Collections.singletonList(track), 0);
    }

    public void playQueue(@NonNull List<Track> tracks, int startIndex) {
        List<Track> safe = validatedCopy(tracks);
        if (safe.isEmpty()) {
            clearQueue();
            return;
        }
        if (startIndex < 0 || startIndex >= safe.size()) {
            throw new IndexOutOfBoundsException("startIndex=" + startIndex + ", size=" + safe.size());
        }
        runOnMain(() -> withController(player -> {
            queueTracks.clear();
            tracksById.clear();
            queueTracks.addAll(safe);
            requestedCurrentIndex = startIndex;
            currentQueueIndex.setValue(startIndex);
            restoreShuffleAfterPlayNext();
            for (Track track : safe) tracksById.put(track.id, track);
            publishQueue();
            player.setMediaItems(toMediaItems(safe), startIndex, 0L);
            player.prepare();
            player.play();
            playbackError.setValue(null);
            refreshSnapshot();
        }));
    }

    public void pause() { withController(Player::pause); }
    public void resume() { withController(Player::play); }
    public void seekTo(long positionMs) {
        if (positionMs < 0) throw new IllegalArgumentException("positionMs must be >= 0");
        withController(player -> {
            player.seekTo(positionMs);
            refreshSnapshot();
        });
    }
    public void next() {
        withController(player -> skipMediaItem(player, true));
    }

    public void previous() {
        withController(player -> skipMediaItem(player, false));
    }

    private void skipMediaItem(MediaController player, boolean forward) {
        boolean shouldResume = player.getPlayWhenReady();
        int oldIndex = player.getCurrentMediaItemIndex();
        long oldPosition = player.getCurrentPosition();
        if (forward) player.seekToNextMediaItem();
        else player.seekToPreviousMediaItem();
        boolean changed = oldIndex != player.getCurrentMediaItemIndex()
                || oldPosition != player.getCurrentPosition();
        if (changed && player.getPlaybackState() == Player.STATE_IDLE) {
            player.prepare();
            if (shouldResume) player.play();
        }
        refreshSnapshot();
    }

    public void addToQueue(@NonNull Track track) {
        runOnMain(() -> withController(player -> {
            tracksById.put(track.id, track);
            queueTracks.add(track);
            publishQueue();
            player.addMediaItem(toMediaItem(track));
            refreshSnapshot();
        }));
    }

    public void playNext(@NonNull Track track) {
        runOnMain(() -> withController(player -> {
            tracksById.put(track.id, track);
            int index = QueueMath.insertionIndexAfterCurrent(
                    player.getCurrentMediaItemIndex(), player.getMediaItemCount());
            queueTracks.add(index, track);
            publishQueue();
            if (player.getShuffleModeEnabled() && player.getCurrentMediaItemIndex() >= 0) {
                player.setShuffleModeEnabled(false);
                restoreShuffleAfterTrackId = track.id;
            } else if (restoreShuffleAfterTrackId != null) {
                // A newer Play Next request becomes the immediate next item.
                restoreShuffleAfterTrackId = track.id;
            }
            player.addMediaItem(index, toMediaItem(track));
            refreshSnapshot();
        }));
    }

    public void removeFromQueue(@NonNull String trackId) {
        runOnMain(() -> withController(player -> {
            int index = indexOfTrack(trackId);
            if (index < 0) return;
            Track removed = queueTracks.remove(index);
            if (indexOfTrack(removed.id) < 0) tracksById.remove(removed.id);
            if (removed.id.equals(restoreShuffleAfterTrackId)) restoreShuffleAfterPlayNext();
            publishQueue();
            if (index < player.getMediaItemCount()) player.removeMediaItem(index);
            refreshSnapshot();
        }));
    }

    public void clearQueue() {
        runOnMain(() -> withController(player -> {
            restoreShuffleAfterPlayNext();
            player.clearMediaItems();
            queueTracks.clear();
            tracksById.clear();
            requestedCurrentIndex = -1;
            restoreShuffleAfterTrackId = null;
            publishQueue();
            currentTrack.setValue(null);
            currentQueueIndex.setValue(-1);
            currentPosition.setValue(0L);
            duration.setValue(0L);
            playbackState.setValue(PlaybackState.IDLE);
        }));
    }

    public void setShuffle(boolean enabled) {
        runOnMain(() -> {
            restoreShuffleAfterTrackId = null;
            withController(player -> {
                player.setShuffleModeEnabled(enabled);
                shuffleEnabled.setValue(player.getShuffleModeEnabled());
            });
        });
    }

    public void setRepeatMode(@NonNull RepeatMode mode) {
        runOnMain(() -> withController(player -> {
            int media3Mode = mode == RepeatMode.ONE ? Player.REPEAT_MODE_ONE
                    : mode == RepeatMode.ALL ? Player.REPEAT_MODE_ALL : Player.REPEAT_MODE_OFF;
            player.setRepeatMode(media3Mode);
            repeatMode.setValue(mode);
        }));
    }

    private void withController(Consumer<MediaController> action) {
        if (closed) return;
        controllerFuture.addListener(() -> {
            if (closed) return;
            try {
                MediaController ready = controller != null ? controller : controllerFuture.get();
                controller = ready;
                action.accept(ready);
            } catch (Exception error) {
                playbackError.setValue("Playback command failed: " + error.getMessage());
            }
        }, mainExecutor);
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else mainHandler.post(action);
    }

    private List<Track> validatedCopy(List<Track> tracks) {
        if (tracks == null) throw new IllegalArgumentException("tracks must not be null");
        List<Track> copy = new ArrayList<>(tracks.size());

        for (Track track : tracks) {
            if (track == null || track.id == null || track.id.trim().isEmpty()
                    || track.contentUri == null || track.contentUri.trim().isEmpty()) {
                throw new IllegalArgumentException("Every queue item needs Track.id and Track.contentUri");
            }
            copy.add(track);
        }
        return copy;
    }

    private List<MediaItem> toMediaItems(List<Track> tracks) {
        List<MediaItem> items = new ArrayList<>(tracks.size());
        for (Track track : tracks) items.add(toMediaItem(track));
        return items;
    }

    private MediaItem toMediaItem(Track track) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .build();
        return new MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.parse(track.contentUri))
                .setMediaMetadata(metadata)
                .build();
    }

    private int indexOfTrack(String id) {
        return QueueMath.firstIndexById(queueTracks, id);
    }

    private void syncQueueFromController() {
        if (controller == null) return;
        List<Track> actual = new ArrayList<>(controller.getMediaItemCount());
        for (int i = 0; i < controller.getMediaItemCount(); i++) {
            MediaItem item = controller.getMediaItemAt(i);
            String id = item.mediaId;
            Track track = tracksById.get(id);
            if (track == null) {
                track = new Track();
                track.id = id;
                track.contentUri = item.localConfiguration == null
                        ? "" : item.localConfiguration.uri.toString();
                track.title = item.mediaMetadata.title == null ? "" : item.mediaMetadata.title.toString();
                track.artist = item.mediaMetadata.artist == null ? "" : item.mediaMetadata.artist.toString();
                track.album = item.mediaMetadata.albumTitle == null ? "" : item.mediaMetadata.albumTitle.toString();
                tracksById.put(id, track);
            }
            actual.add(track);
        }
        queueTracks.clear();
        queueTracks.addAll(actual);
        Set<String> liveIds = new HashSet<>();
        for (Track track : actual) liveIds.add(track.id);
        tracksById.keySet().retainAll(liveIds);
        publishQueue();
    }

    private void publishQueue() {
        queue.setValue(Collections.unmodifiableList(new ArrayList<>(queueTracks)));
    }

    private void restoreShuffleAfterPlayNext() {
        if (restoreShuffleAfterTrackId == null) return;
        restoreShuffleAfterTrackId = null;
        if (controller != null) {
            controller.setShuffleModeEnabled(true);
            shuffleEnabled.setValue(true);
        }
    }

    private void updatePlaybackState() {
        if (controller == null) {
            playbackState.setValue(PlaybackState.IDLE);
            return;
        }
        if (controller.isPlaying()) {
            playbackState.setValue(PlaybackState.PLAYING);
            return;
        }
        switch (controller.getPlaybackState()) {
            case Player.STATE_BUFFERING: playbackState.setValue(PlaybackState.BUFFERING); break;
            case Player.STATE_READY: playbackState.setValue(PlaybackState.PAUSED); break;
            case Player.STATE_ENDED: playbackState.setValue(PlaybackState.ENDED); break;
            default: playbackState.setValue(PlaybackState.IDLE); break;
        }
    }

    private void refreshSnapshot() {
        if (controller == null) return;
        int index = controller.getCurrentMediaItemIndex();
        requestedCurrentIndex = index;
        currentQueueIndex.setValue(index);
        Track track = index >= 0 && index < queueTracks.size() ? queueTracks.get(index) : null;
        currentTrack.setValue(track);
        long pos = Math.max(0L, controller.getCurrentPosition());
        long dur = controller.getDuration();
        currentPosition.setValue(pos);
        duration.setValue(dur == C.TIME_UNSET || dur < 0 ? 0L : dur);
        shuffleEnabled.setValue(controller.getShuffleModeEnabled());
        int mode = controller.getRepeatMode();
        repeatMode.setValue(mode == Player.REPEAT_MODE_ONE ? RepeatMode.ONE
                : mode == Player.REPEAT_MODE_ALL ? RepeatMode.ALL : RepeatMode.OFF);
    }

    private void releaseControllerFuture() {
        if (controller != null) {
            controller.removeListener(listener);
            controller = null;
        }
        MediaController.releaseFuture(controllerFuture);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        mainHandler.removeCallbacks(positionTicker);
        mainHandler.post(this::releaseControllerFuture);
    }
}
