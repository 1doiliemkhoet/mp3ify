package io.mp3ify.android.music.source;

import android.content.Context;
import java.io.IOException;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;
import androidx.documentfile.provider.DocumentFile;
import io.mp3ify.android.music.model.Track;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** SAF tree source. It only traverses the tree URI explicitly granted by the user. */
public final class SafFolderMusicSource implements MusicSource {
    private static final int MAX_DEPTH=32;
    private static final String[] CHILD_COLUMNS={
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED
    };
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
        walk(tree,DocumentsContract.getDocumentId(tree),tracks,0);
        return tracks;
    }
    private boolean hasPersistedGrant(Uri uri) {
        for(android.content.UriPermission p:context.getContentResolver().getPersistedUriPermissions())
            if(p.getUri().equals(uri)&&p.isReadPermission()) return true;
        return false;
    }
    private void walk(Uri tree,String parentDocumentId,List<Track> out,int depth) throws Exception {
        if(depth>MAX_DEPTH) throw new IllegalStateException("Folder nesting exceeds supported scan depth; no tracks were removed.");
        Uri childrenUri=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parentDocumentId);
        try(Cursor cursor=context.getContentResolver().query(childrenUri,CHILD_COLUMNS,null,null,null)) {
            // DocumentFile.listFiles() can turn provider query failures into an empty array.
            // A null cursor must instead fail the scan so the manager cannot prune cached rows.
            if(cursor==null) throw new IllegalStateException("Could not enumerate selected folder; no tracks were removed.");
            int idColumn=cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameColumn=cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeColumn=cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE);
            int sizeColumn=cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
            int modifiedColumn=cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            while(cursor.moveToNext()) {
                String documentId=cursor.getString(idColumn);
                String name=cursor.isNull(nameColumn)?null:cursor.getString(nameColumn);
                String mime=cursor.isNull(mimeColumn)?null:cursor.getString(mimeColumn);
                if(documentId==null || mime==null) throw new IllegalStateException("Folder provider returned incomplete metadata; no tracks were removed.");
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    walk(tree,documentId,out,depth+1);
                    continue;
                }
                if(!mime.toLowerCase(Locale.ROOT).startsWith("audio/")) continue;
                Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,documentId);
                Track t=new Track();
                t.id=MusicSourceRegistry.trackId(uri.toString());
                t.contentUri=uri.toString();
                t.mediaStoreVolume=MusicSourceRegistry.volume(record.id);
                t.mediaStoreId=Integer.toUnsignedLong(uri.toString().hashCode());
                t.scanToken="";
                t.title=name==null?"Unknown title":stripExtension(name);
                t.mimeType=mime;
                t.fileSize=sizeColumn>=0&&!cursor.isNull(sizeColumn)?Math.max(0,cursor.getLong(sizeColumn)):0;
                t.dateModified=modifiedColumn>=0&&!cursor.isNull(modifiedColumn)?Math.max(0,cursor.getLong(modifiedColumn)/1000L):0;
                readMetadata(uri,t);
                out.add(t);
            }
        } catch(SecurityException e) {
            throw e;
        } catch(RuntimeException e) {
            IOException io=findIOException(e);
            if(io!=null) throw new IOException("SAF provider I/O failed while enumerating a folder; existing imported tracks were preserved.",io);
            throw new IllegalStateException("Folder scan failed before completion; existing imported tracks were preserved.",e);
        }
    }
    private static IOException findIOException(Throwable error) {
        Throwable current=error;
        java.util.Set<Throwable> seen=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable,Boolean>());
        while(current!=null && seen.add(current)) {
            if(current instanceof IOException) return (IOException)current;
            current=current.getCause();
        }
        return null;
    }
    private void readMetadata(Uri uri,Track t) {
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
        } catch(SecurityException e) {
            throw e;
        } catch(RuntimeException ignored) {
            // Metadata extraction is best-effort; the content URI may still be playable.
        } finally {
            // release() declares IOException; cleanup must not mask a successful scan or metadata result.
            try { retriever.release(); } catch(IOException ignored) {} catch(RuntimeException ignored) {}
        }
    }
    private static String stripExtension(String name) {
        int dot=name.lastIndexOf('.'); return dot>0?name.substring(0,dot):name;
    }
}
