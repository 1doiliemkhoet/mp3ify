package io.mp3ify.android.music.source;

import android.content.Context;
import android.net.Uri;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.model.Track;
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
    MusicSourceManager(Context context,MusicDatabase db,MusicSourceRegistry registry,Executor worker) {
        this.context=context.getApplicationContext(); this.db=db; this.registry=registry; this.worker=worker;
    }
    public MusicSourceRegistry registry(){return registry;}

    public MusicSourceRecord connectFolder(Uri treeUri,String displayName) {
        if(treeUri==null) throw new IllegalArgumentException("Folder URI is required");
        int flags=android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try { context.getContentResolver().takePersistableUriPermission(treeUri,flags & android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch(SecurityException e) { throw new IllegalStateException("Android did not grant persistent read access to this folder",e); }
        return registry.addFolder(displayName==null||displayName.trim().isEmpty()?"Selected folder":displayName,treeUri);
    }

    public CompletableFuture<SyncResult> sync(MusicSourceRecord record) {
        return CompletableFuture.supplyAsync(()->syncBlocking(record),worker);
    }
    private SyncResult syncBlocking(MusicSourceRecord record) {
        try {
            MusicSource source=new SafFolderMusicSource(context,record);
            List<Track> tracks=source.scan();
            String token=UUID.randomUUID().toString();
            for(Track t:tracks) t.scanToken=token;
            String volume=MusicSourceRegistry.volume(record.id);
            db.runInTransaction(()->{
                if(!tracks.isEmpty()) db.trackDao().upsertAll(tracks);
                db.trackDao().deleteNotSeenForSource(volume,token);
            });
            return new SyncResult(record.id,tracks.size(),null,true);
        } catch(Exception e) {
            return new SyncResult(record.id,0,e.getMessage()==null?e.getClass().getSimpleName():e.getMessage(),false);
        }
    }

    public CompletableFuture<Boolean> remove(MusicSourceRecord record) {
        return CompletableFuture.supplyAsync(()->{
            boolean removed=registry.remove(record.id);
            db.trackDao().deleteSourceTracks(MusicSourceRegistry.volume(record.id));
            try {
                Uri uri=Uri.parse(record.uri);
                context.getContentResolver().releasePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch(Exception ignored) {}
            return removed;
        },worker);
    }
}
