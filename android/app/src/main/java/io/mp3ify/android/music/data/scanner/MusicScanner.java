package io.mp3ify.android.music.data.scanner;
import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import androidx.core.content.ContextCompat;
import android.content.ContentUris;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.model.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
public class MusicScanner {
 private static final int PAGE_SIZE=250;
 private static final String[] COLUMNS={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,
  MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,MediaStore.Audio.Media.ALBUM_ID,
  MediaStore.Audio.Media.ARTIST_ID,MediaStore.Audio.Media.ALBUM_ARTIST,MediaStore.Audio.Media.DURATION,
  MediaStore.Audio.Media.MIME_TYPE,MediaStore.Audio.Media.SIZE,MediaStore.Audio.Media.TRACK,
  MediaStore.Audio.Media.YEAR,MediaStore.Audio.Media.DATE_MODIFIED,MediaStore.Audio.Media.DATE_ADDED,
  MediaStore.MediaColumns.VOLUME_NAME};
 private final Context context;private final MusicDatabase db;
 public MusicScanner(Context context,MusicDatabase db){this.context=context.getApplicationContext();this.db=db;}
 public static String requiredReadPermission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
 public boolean hasReadPermission(){return ContextCompat.checkSelfPermission(context,requiredReadPermission())==PackageManager.PERMISSION_GRANTED;}
 /** Call on a worker thread. No stale rows are removed unless every page was read successfully. */
 public ScanResult scan(){
  if(!hasReadPermission())return new ScanResult(false,true,0,0,"Audio read permission denied");
  String token=UUID.randomUUID().toString();int found=0;long lastId=-1;
  Uri collection=MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
  try{
   while(true){
    Bundle args=new Bundle();
    args.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,MediaStore.Audio.Media._ID+" ASC");
    args.putInt(ContentResolver.QUERY_ARG_LIMIT,PAGE_SIZE);
    String selection=MediaStore.Audio.Media._ID+" > ? AND "+MediaStore.Audio.Media.IS_MUSIC+" != 0";
    args.putString(ContentResolver.QUERY_ARG_SQL_SELECTION,selection);
    args.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,new String[]{Long.toString(lastId)});
    List<Track> tracks=new ArrayList<>();Map<String,Artist> artists=new LinkedHashMap<>();Map<String,Album> albums=new LinkedHashMap<>();
    try(Cursor c=context.getContentResolver().query(collection,COLUMNS,args)){
     if(c==null)throw new IllegalStateException("MediaStore returned null cursor");
     if(!c.moveToFirst())break;
     do{
      long mediaId=num(c,MediaStore.Audio.Media._ID);lastId=mediaId;
      String volume=str(c,MediaStore.MediaColumns.VOLUME_NAME);if(volume==null||volume.isEmpty())volume="external";
      Track t=new Track();t.mediaStoreVolume=volume;t.mediaStoreId=mediaId;t.id=hash("track:"+volume+":"+mediaId);
      Uri item=ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume),mediaId);t.contentUri=item.toString();
      t.title=nonEmpty(str(c,MediaStore.Audio.Media.TITLE),"Unknown title");t.artist=str(c,MediaStore.Audio.Media.ARTIST);
      t.album=str(c,MediaStore.Audio.Media.ALBUM);t.albumArtist=str(c,MediaStore.Audio.Media.ALBUM_ARTIST);
      t.durationMs=num(c,MediaStore.Audio.Media.DURATION);t.mimeType=str(c,MediaStore.Audio.Media.MIME_TYPE);
      t.fileSize=num(c,MediaStore.Audio.Media.SIZE);t.trackNumber=(int)num(c,MediaStore.Audio.Media.TRACK);
      t.year=(int)num(c,MediaStore.Audio.Media.YEAR);t.dateModified=num(c,MediaStore.Audio.Media.DATE_MODIFIED);
      t.dateAdded=num(c,MediaStore.Audio.Media.DATE_ADDED);t.scanToken=token;
      if(t.artist!=null&&!t.artist.trim().isEmpty()){
       t.artistId=hash("artist:"+t.artist.trim().toLowerCase(Locale.ROOT));Artist a=new Artist();a.id=t.artistId;a.name=t.artist.trim();a.updatedAt=System.currentTimeMillis();artists.put(a.id,a);
      }
      if(t.album!=null&&!t.album.trim().isEmpty()){
       t.albumId=hash("album:"+volume+":"+num(c,MediaStore.Audio.Media.ALBUM_ID));Album a=new Album();a.id=t.albumId;a.title=t.album.trim();
       a.artistId=t.artistId;a.artist=t.artist;a.albumArtist=t.albumArtist;a.year=t.year;a.updatedAt=System.currentTimeMillis();albums.put(a.id,a);
      }
      tracks.add(t);
     }while(c.moveToNext());
    }
    if(!tracks.isEmpty()){db.runInTransaction(()->{db.artistDao().upsertAll(new ArrayList<>(artists.values()));db.albumDao().upsertAll(new ArrayList<>(albums.values()));db.trackDao().upsertAll(tracks);});found+=tracks.size();}
    if(tracks.size()<PAGE_SIZE)break;
   }
   final int[] removed={0};db.runInTransaction(()->{removed[0]=db.trackDao().deleteNotSeenInScan(token);db.albumDao().deleteUnused();db.artistDao().deleteUnused();});
   return new ScanResult(true,false,found,removed[0],null);
  }catch(SecurityException e){return new ScanResult(false,true,found,0,e.getMessage());}
   catch(Exception e){return new ScanResult(false,false,found,0,e.getMessage());}
 }
 private static String str(Cursor c,String column){int i=c.getColumnIndex(column);return i<0||c.isNull(i)?null:c.getString(i);}
 private static long num(Cursor c,String column){int i=c.getColumnIndex(column);return i<0||c.isNull(i)?0:c.getLong(i);}
 private static String nonEmpty(String s,String fallback){return s==null||s.trim().isEmpty()?fallback:s.trim();}
 private static String hash(String value){try{byte[] b=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x));return s.toString();}catch(Exception e){throw new IllegalStateException(e);}}
}