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

Requires JDK 17, Android SDK 35 and Gradle 8.9:

```bash
gradle -p android :app:assembleDebug
gradle -p android :app:testDebugUnitTest
```

The Android CI builds the ARM64 debug APK. MediaStore behavior, permission flows and artwork extraction still require Android device/emulator verification.
