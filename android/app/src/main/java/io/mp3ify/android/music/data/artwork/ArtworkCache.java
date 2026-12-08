package io.mp3ify.android.music.data.artwork;
import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import io.mp3ify.android.music.model.Track;
import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;
/** Embedded artwork cache. Audio content is read only and is never copied. */
public class ArtworkCache {
 private final Context context;private final File directory;
 public ArtworkCache(Context context){this.context=context.getApplicationContext();directory=new File(context.getCacheDir(),"music-artwork");}
 /** Call off the main thread. Returns null when the audio item has no embedded artwork. */
 public File getCachedArtwork(Track track)throws IOException{
  if(!directory.exists()&&!directory.mkdirs())throw new IOException("Cannot create artwork cache");
  File target=new File(directory,key(track.id+":"+track.dateModified)+".jpg");if(target.isFile()&&target.length()>0)return target;
  MediaMetadataRetriever retriever=new MediaMetadataRetriever();File temp=new File(directory,target.getName()+".tmp");
  try{
   retriever.setDataSource(context,Uri.parse(track.contentUri));byte[] picture=retriever.getEmbeddedPicture();
   if(picture==null||picture.length==0)return null;
   try(FileOutputStream out=new FileOutputStream(temp)){out.write(picture);out.getFD().sync();}
   if(!temp.renameTo(target))throw new IOException("Cannot publish artwork cache");return target;
  }catch(RuntimeException e){throw new IOException("Unable to extract embedded artwork",e);}
  finally{try{retriever.release();}catch(RuntimeException ignored){}if(temp.exists())temp.delete();}
 }
 public void clear(){File[] files=directory.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();}
 private static String key(String value)throws IOException{
  try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b));return out.toString();}
  catch(Exception e){throw new IOException(e);}
 }
}