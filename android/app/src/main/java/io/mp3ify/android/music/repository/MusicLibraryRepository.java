package io.mp3ify.android.music.repository;
import androidx.lifecycle.LiveData;
import io.mp3ify.android.music.model.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
/** Stable API contract for Player Engine and UI; Room implementation remains internal. */
public interface MusicLibraryRepository {
 LiveData<List<Track>> observeTracks();
 LiveData<List<Track>> observeTracksByAlbum(String albumId);
 LiveData<List<Track>> observeTracksByArtist(String artistId);
 LiveData<List<Track>> observeTracksByPlaylist(String playlistId);
 LiveData<List<Track>> observeFavorites();
 LiveData<List<Track>> searchTracks(String query,int limit);
 LiveData<List<Album>> observeAlbums();
 LiveData<List<Artist>> observeArtists();
 LiveData<List<Playlist>> observePlaylists();
 CompletableFuture<Track> getTrackById(String trackId);
 CompletableFuture<Album> getAlbumById(String albumId);
 CompletableFuture<Artist> getArtistById(String artistId);
 CompletableFuture<String> createPlaylist(String name);
 CompletableFuture<Void> renamePlaylist(String playlistId,String name);
 CompletableFuture<Void> deletePlaylist(String playlistId);
 CompletableFuture<Void> addTrackToPlaylist(String playlistId,String trackId);
 CompletableFuture<Void> removeTrackFromPlaylist(String playlistId,String trackId);
 CompletableFuture<Void> reorderPlaylist(String playlistId,List<String> orderedTrackIds);
 CompletableFuture<Void> setFavorite(String trackId,boolean favorite);
 CompletableFuture<Boolean> isFavorite(String trackId);
}