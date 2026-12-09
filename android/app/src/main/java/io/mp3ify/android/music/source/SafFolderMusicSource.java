package io.mp3ify.android.music.source;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.documentfile.provider.DocumentFile;
import io.mp3ify.android.music.model.Track;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** SAF tree source. It only traverses the tree URI explicitly granted by the user. */
public final class SafFolderMusicSource implements MusicSource {
    private static final int MAX_DEPTH=32;
    private final Context context;
    private final MusicSourceRecord record;
    public SafFolderMusicSource(Context context, MusicSourceRecord record) {
        this.context=context.getApplicationContext(); this.record=record;
    }
    @Override public String id(){return record.id;}
    @Override public String type(){return record.type;}
    @Override public String displayName(){return record.name;}

    @Override public List<Track> scan() throws Exception {
        Uri tree=Uri.parse(record.uri);
        if(!hasPersistedGrant(tree)) throw new SecurityException("Folder access permission was revoked. Reconnect this folder.");
        DocumentFile root=DocumentFile.fromTreeUri(context,tree);
        if(root==null || !root.canRead()) throw new SecurityException("Selected folder is unavailable or unreadable.");
        List<Track> tracks=new ArrayList<>();
        walk(root,tracks,0);
        return tracks;
    }
    private boolean hasPersistedGrant(Uri uri) {
        for(android.content.UriPermission p:context.getContentResolver().getPersistedUriPermissions())
            if(p.getUri().equals(uri)&&p.isReadPermission()) return true;
        return false;
    }
    private void walk(DocumentFile folder,List<Track> out,int depth) throws Exception {
        // A truncated traversal must fail: the manager prunes stale rows only after scan() succeeds.
        if(depth>MAX_DEPTH) throw new IllegalStateException("Folder nesting exceeds supported scan depth; no tracks were removed.");
        DocumentFile[] children=folder.listFiles();
        if(children==null) throw new IllegalStateException("Could not enumerate selected folder; no tracks were removed.");
        for(DocumentFile child:children) {
            if(child==null) throw new IllegalStateException("Folder provider returned an invalid entry; no tracks were removed.");
            if(child.isDirectory()) { walk(child,out,depth+1); continue; }
            if(!child.isFile()) continue;
            String mime=child.getType();
            if(mime==null || !mime.toLowerCase(Locale.ROOT).startsWith("audio/")) continue;
            Uri uri=child.getUri();
            Track t=new Track();
            t.id=MusicSourceRegistry.trackId(uri.toString());
            t.contentUri=uri.toString();
            t.mediaStoreVolume=MusicSourceRegistry.volume(record.id);
            t.mediaStoreId=Integer.toUnsignedLong(uri.toString().hashCode());
            t.scanToken="";
            t.title=child.getName()==null?"Unknown title":stripExtension(child.getName());
            t.mimeType=mime;
            t.fileSize=Math.max(0,child.length());
            t.dateModified=Math.max(0,child.lastModified()/1000L);
            MediaMetadataRetriever retriever=new MediaMetadataRetriever();
            try {
                retriever.setDataSource(context,uri);
                String title=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                String artist=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                String album=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
                String duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if(!MusicSourceRecord.blank(title)) t.title=title;
                t.artist=artist; t.album=album;
                if(!MusicSourceRecord.blank(artist)) t.artistId=MusicSourceRegistry.sha256("artist:"+artist.trim().toLowerCase(Locale.ROOT));
                if(!MusicSourceRecord.blank(album)) t.albumId=MusicSourceRegistry.sha256("album:"+record.id+":"+album.trim().toLowerCase(Locale.ROOT)+":"+String.valueOf(artist).toLowerCase(Locale.ROOT));
                t.albumArtist=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
                String trackNumber=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER);
                if(!MusicSourceRecord.blank(trackNumber)) try { t.trackNumber=Integer.parseInt(trackNumber.split("/")[0]); } catch(NumberFormatException ignored) {}
                String year=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR);
                if(!MusicSourceRecord.blank(year)) try { t.year=Integer.parseInt(year); } catch(NumberFormatException ignored) {}
                if(!MusicSourceRecord.blank(duration)) try { t.durationMs=Long.parseLong(duration); } catch(NumberFormatException ignored) {}
            } catch(SecurityException e) { throw e; }
            catch(RuntimeException ignored) { /* Unsupported metadata does not make a playable URI invalid. */ }
            finally { try { retriever.release(); } catch(RuntimeException ignored) {} }
            out.add(t);
        }
    }
    private static String stripExtension(String name) {
        int dot=name.lastIndexOf('.'); return dot>0?name.substring(0,dot):name;
    }
}
