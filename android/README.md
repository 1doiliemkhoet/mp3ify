# MP3ify Android

ARM64 Android app (minSdk 29, targetSdk 35). The existing downloader and Windows CLI remain separate from the Music Library module.

## Music Library architecture

Java package: `io.mp3ify.android.music`. Room database: `mp3ify-music.db`, schema version 1.

- MediaStore is the source of truth for device audio. Audio bytes are never copied into Room.
- `Track.id` is SHA-256 of MediaStore volume name + row ID; `Track.contentUri` is the access URI for playback. IDs remain stable while the MediaStore row identity remains stable.
- Artist IDs use normalized artist names. Album IDs use volume name + MediaStore album ID.
- Track metadata: title, artist, album, album artist, duration, MIME type, file size, track number, year and MediaStore timestamps.
- `playlist_tracks` stores playlist membership and explicit ordering; `favorites` stores favorite membership and timestamp.
- Scanner pages through the merged `MediaStore.VOLUME_EXTERNAL` collection (250 rows), ordered by `(MediaStore _ID, VOLUME_NAME)` with a composite keyset cursor. Track identity remains volume-scoped. Stale tracks are deleted only after a complete scan. Permission denial, interruption or provider errors retain existing records.
- Scanner regression tests use an injected page source to cover complete-scan pruning, permission denial, provider failure before/after a successful page, page-boundary completeness, and equal MediaStore IDs across volume names. This verifies reconciliation and composite cursor behavior at the scanner boundary; it does not replace a physical multi-volume Android device/emulator test.
- ArtworkCache extracts embedded artwork into app cache and does not create audio copies.

## Permission and scanner

Request `MusicScanner.requiredReadPermission()` at runtime, then call `hasReadPermission()`. Android 13+ uses `READ_MEDIA_AUDIO`; Android 10–12 uses `READ_EXTERNAL_STORAGE`. Run `MusicScanner.scan()` on a worker thread. Only `ScanResult.complete == true` confirms reconciliation.

## Public API contract (Chat 02 / Chat 03)

Construct `MusicLibraryRepository repository = new MusicLibraryRepositoryImpl(MusicDatabase.getInstance(context))`.

- Observe: `observeTracks()`, `observeTracksByAlbum(albumId)`, `observeTracksByArtist(artistId)`, `observeTracksByPlaylist(playlistId)`, `observeFavorites()`.
- Collections: `observeAlbums()`, `observeArtists()`, `observePlaylists()`.
- Search: `searchTracks(query, limit)`.
- Lookup: `getTrackById(trackId)` returns `CompletableFuture<Track>`.
- Playlist mutations: create, rename, delete, add, remove and reorder; each returns `CompletableFuture`.
- Favorites: `setFavorite(trackId, boolean)` and `isFavorite(trackId)`.
- Observe methods return Room-backed `LiveData`; collect them with a lifecycle owner. Mutations and ID lookups execute on a background executor.
- Player Engine must use `Track.id` as queue identity and `Track.contentUri` as playback source. Do not depend on filesystem paths or DAO classes.

## Database migration policy

Version 1 is the initial schema. Do not enable destructive migration. Every future schema change must increment the version, commit Room's exported schema under `app/schemas`, and include an explicit Room `Migration`.

## Build and tests

Requires JDK 17, Android SDK 36 and Gradle 8.11.1:

```bash
gradle -p android :app:assembleDebug
gradle -p android :app:testDebugUnitTest
```

The Android CI builds the ARM64 debug APK. MediaStore behavior, permission flows and artwork extraction still require Android device/emulator verification.


## Player Engine (Chat 02)

The Player Engine is a Media3 1.11.1-backed runtime service. It does not add a Track entity or persistence layer.

### Architecture and lifecycle

- `io.mp3ify.android.player.PlaybackService` owns one ExoPlayer and one MediaSession through Media3 `MediaSessionService` (stable 1.11.1; compileSdk 36 / AGP 8.10.1 / Gradle 8.11.1). Media3 owns foreground promotion and the media notification while playback is active.
- `PlayerEngine` is the UI-facing facade. Create one with `PlayerEngine.connect(context, musicLibraryRepository)`, observe its LiveData, and call its playback/queue methods from UI or ViewModel code.
- Media item identity is `Track.id`; source is `Uri.parse(Track.contentUri)`. Title, artist and album are passed to MediaSession metadata.
- Queue is in-memory only. The engine never creates a Room table, queries DAOs directly, or copies audio files.
- ExoPlayer handles audio focus when configured with audio attributes and `handleAudioFocus=true`; it also handles audio-becoming-noisy (wired headset unplug/Bluetooth disconnect). MediaSession supplies system/lock-screen/headset media controls.
- Android 13+ notification display is subject to the app's runtime `POST_NOTIFICATIONS` permission. The host UI should request it contextually; playback service permissions are declared in the manifest.

### Public API for Chat 03

```java
PlayerEngine player = PlayerEngine.connect(context, musicLibraryRepository);
player.play(track);
player.playQueue(tracks, startIndex);
player.pause();
player.resume();
player.seekTo(positionMs);
player.next();
player.previous();
player.addToQueue(track);
player.playNext(track);
player.removeFromQueue(trackId);
player.clearQueue();
player.setShuffle(true);
player.setRepeatMode(RepeatMode.ONE); // OFF, ONE, ALL

player.currentTrack().observe(owner, track -> { /* render current item */ });
player.playbackState().observe(owner, state -> { /* IDLE, BUFFERING, PLAYING, PAUSED, ENDED */ });
player.currentPosition().observe(owner, positionMs -> { /* progress */ });
player.duration().observe(owner, durationMs -> { /* duration */ });
player.queue().observe(owner, tracks -> { /* queue in timeline order */ });
player.currentQueueIndex().observe(owner, index -> { /* -1 when none */ });
player.shuffleEnabled().observe(owner, enabled -> { /* shuffle */ });
player.repeatMode().observe(owner, mode -> { /* repeat */ });
player.playbackError().observe(owner, message -> { /* nullable error */ });

// Optional: resolve by canonical library ID, without direct DAO access.
player.playTrackById(trackId);
```

Call `player.close()` when the owning UI/controller scope is permanently finished. Do not close it on every Activity pause; playback must outlive the Activity. Queue order exposed to UI is the timeline order; shuffle changes traversal order, not the underlying queue list. Repeated Track IDs are allowed as distinct queue entries; `removeFromQueue(trackId)` removes the first matching occurrence.

### Runtime verification boundary

Build/unit-test results are reported in the workstream PR and CI. No physical device/emulator playback, screen-off, audio-focus interruption, notification permission, Bluetooth/headset, or lock-screen test is claimed until run on a real Android target.


## Android UI/UX (Chat 03)

The launcher now opens `MusicHomeActivity`, a native Android Views experience that consumes the existing Room-backed `MusicLibraryRepository` and Media3 `PlayerEngine`. The original downloader remains available through `MainActivity`; its SEND intent entry point is retained.

- Home surfaces actual tracks, albums, artists and playlists from repository LiveData.
- Library exposes songs, artists, albums, playlists and favorites; search delegates to `searchTracks`.
- Now Playing, mini-player and queue bind to PlayerEngine LiveData and public controls.
- Playlist creation and playback use the existing repository contract.
- Embedded artwork is loaded asynchronously through `ArtworkCache`.
- Settings exposes theme, permission, scan and downloader actions.
- Music access uses `MusicScanner.requiredReadPermission()`; scans run on a worker executor.
- No new database, playback service, Track model or third-party UI dependency is introduced.

Build and device verification remain required. The UI implementation has not yet been certified on a physical Android device; accessibility, compact-screen layout, artwork rendering and playback lifecycle need runtime QA.


## Music Sources (Chat 04)

### Supported now: user-selected local folders (SAF)

- The Settings > Music Sources screen connects folders using Android's Storage Access Framework. MP3fy only traverses the selected tree URI; it does not crawl arbitrary filesystem paths.
- Read access is persisted with `takePersistableUriPermission`. If the grant is revoked or the provider/device disappears, sync reports the source unavailable and preserves the last successful imported rows.
- Audio documents are mapped to the existing Room `Track` entity. `Track.contentUri` is the document content URI and is passed unchanged to the existing Media3 PlayerEngine. Metadata is read with `MediaMetadataRetriever`; artist/album metadata is mapped to the existing Artist/Album entities.
- Source definitions are stored in app-private SharedPreferences; no passwords or access tokens are stored. Imported rows use the reserved `source:` namespace in the existing `Track.mediaStoreVolume` field. No second Track model/database or Room schema migration is introduced.
- Source sync runs on a worker executor and upserts + prunes rows for that one source in a Room transaction. Failed/incomplete scans do not prune old rows. MediaStore reconciliation explicitly excludes all `source:` rows so a normal device scan cannot delete imported tracks.
- Disconnect removes that source's imported tracks and releases its persisted read grant. Playlist/favorite references follow existing Room foreign-key behavior.

### External storage / USB OTG

A USB/OTG volume is available through this same SAF flow only when Android's document picker and the attached storage provider expose it and grant a readable tree URI. The app does not bypass Android storage permissions or retain raw filesystem paths. Unplug/revocation failures are reported as unavailable; last successful rows are retained until the user reconnects or explicitly disconnects.

### Online services — integration decision

- The existing Android downloader uses yt-dlp Android + FFmpeg for a user-entered HTTP(S) download/convert workflow. It is not a general streaming API, does not establish playback rights, and is not reused as a hidden streaming resolver.
- No third-party online streaming provider is enabled by this workstream. A provider must expose a documented, permitted API and grant the required playback rights; provider-specific OAuth tokens must use Android Keystore-backed secure storage and must never be logged or stored in plaintext preferences.
- Sites without a documented authorized API, services that prohibit this use, private/undocumented endpoints, DRM/paywall bypass and unauthorized downloads are **NOT SUPPORTED**. No scraping or private API emulation is performed.

### Adding another provider

Implement `MusicSource` with a stable source ID/type and a scan/resolution contract; namespace its rows under `source:<type>:` in the existing Track model. Keep URI grants/auth lifecycle provider-owned, map metadata to the existing Track/Artist/Album models, and ensure provider-specific sync prunes only its own namespace after a complete successful scan. PlayerEngine remains source-agnostic as long as the provider supplies a playable Android content/https URI that its data source can legally and technically open.
