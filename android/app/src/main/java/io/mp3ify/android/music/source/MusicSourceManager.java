package io.mp3ify.android.music.source;

import android.content.Context;
import android.net.Uri;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.model.Track;
import io.mp3ify.android.music.model.Artist;
import io.mp3ify.android.music.model.Album;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Coordinates source lifecycle and writes imported tracks into the canonical Room library. */
public final class MusicSourceManager {
    public static final class SyncResult {
        public final String sourceId;
        public final int imported;
        public final String error;
        public final boolean complete;
        SyncResult(String id,int count,String error,boolean complete){sourceId=id;imported=count;this.error=error;this.complete=complete;}
    }
    private final Context context;
    private final MusicDatabase db;
    private final MusicSourceRegistry registry;
    private final Executor worker;
    public MusicSourceManager(Context context,MusicDatabase db) {
        this(context,db,new MusicSourceRegistry(context),Executors.newSingleThreadExecutor());
    }
    public MusicSourceManager(Context context,MusicDatabase db,MusicSourceRegistry registry,Executor worker) {
        this.context=context.getApplicationContext(); this.db=db; this.registry=registry; this.worker=worker;
    }
    public MusicSourceRegistry registry(){return registry;}

    public MusicSourceRecord connectFolder(Uri treeUri,String displayName) {
        if(treeUri==null) throw new IllegalArgumentException("Folder URI is required");
        try { context.getContentResolver().takePersistableUriPermission(treeUri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch(SecurityException e) { throw new IllegalStateException("Android did not grant persistent read access to this folder",e); }
        return registry.addFolder(displayName==null||displayName.trim().isEmpty()?"Selected folder":displayName,treeUri);
    }

    public CompletableFuture<SyncResult> sync(MusicSourceRecord record) {
        return sync(new SafFolderMusicSource(context,record));
    }
    /** Generic entry point for future local, removable or authorized online providers. */
    public CompletableFuture<SyncResult> sync(MusicSource source) {
        return CompletableFuture.supplyAsync(()->syncBlocking(source),worker);
    }
    private SyncResult syncBlocking(MusicSource source) {
        try {
            List<Track> tracks=source.scan();
            String token=UUID.randomUUID().toString();
            String volume=MusicSourceRegistry.namespace(source.type(),source.id());
            for(Track t:tracks) {
                if(t==null || t.id==null || t.id.trim().isEmpty() || t.contentUri==null || t.contentUri.trim().isEmpty())
                    throw new IllegalStateException("Source returned a track without a stable ID or playable URI");
                t.mediaStoreVolume=volume;
                t.scanToken=token;
            }
            Map<String,Artist> artists=new LinkedHashMap<>();
            Map<String,Album> albums=new LinkedHashMap<>();
            for(Track t:tracks) {
                if(t.artistId!=null && t.artist!=null) {
                    Artist a=new Artist(); a.id=t.artistId; a.name=t.artist; a.updatedAt=System.currentTimeMillis(); artists.put(a.id,a);
                }
                if(t.albumId!=null && t.album!=null) {
                    Album a=new Album(); a.id=t.albumId; a.title=t.album; a.artistId=t.artistId; a.artist=t.artist;
                    a.albumArtist=t.albumArtist; a.year=t.year; a.updatedAt=System.currentTimeMillis(); albums.put(a.id,a);
                }
            }
            db.runInTransaction(()->{
                if(!artists.isEmpty()) db.artistDao().upsertAll(new ArrayList<>(artists.values()));
                if(!albums.isEmpty()) db.albumDao().upsertAll(new ArrayList<>(albums.values()));
                if(!tracks.isEmpty()) db.trackDao().upsertAll(tracks);
                db.trackDao().deleteNotSeenForSource(volume,token);
                db.albumDao().deleteUnused();
                db.artistDao().deleteUnused();
            });
            return new SyncResult(source.id(),tracks.size(),null,true);
        } catch(IOException e) {
            return new SyncResult(source.id(),0,"I/O error while reading source; previous tracks were preserved. "+errorMessage(e),false);
        } catch(SecurityException e) {
            return new SyncResult(source.id(),0,"Source permission or access error; previous tracks were preserved. "+errorMessage(e),false);
        } catch(Exception e) {
            return new SyncResult(source.id(),0,"Source sync failed; previous tracks were preserved. "+errorMessage(e),false);
        }
    }
    private static String errorMessage(Exception e) {
        return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
    }

    public CompletableFuture<Boolean> remove(MusicSourceRecord record) {
        return CompletableFuture.supplyAsync(()->{
            boolean removed=registry.remove(record.id);
            String volume=MusicSourceRegistry.namespace(record.type,record.id);
            db.runInTransaction(()->{
                db.trackDao().deleteSourceTracks(volume);
                db.albumDao().deleteUnused();
                db.artistDao().deleteUnused();
            });
            try {
                Uri uri=Uri.parse(record.uri);
                context.getContentResolver().releasePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch(Exception ignored) {}
            return removed;
        },worker);
    }
}
