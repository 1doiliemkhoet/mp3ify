package io.mp3ify.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.content.ContentValues;
import android.provider.MediaStore;
import android.widget.*;
import android.view.View;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import java.io.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class DownloaderActivity extends Activity {
 private final ExecutorService worker = Executors.newSingleThreadExecutor();
 private EditText url;
 private Spinner mode, bitrate;
 private TextView status;
 private Button download, convert, update;
 private boolean ready;
 @Override public void onCreate(Bundle state) {
  super.onCreate(state);
  LinearLayout layout = new LinearLayout(this);
  layout.setOrientation(1); layout.setPadding(32,48,32,32);
  TextView title = new TextView(this); title.setText("MP3ify"); title.setTextSize(30); layout.addView(title);
  url = new EditText(this); url.setHint("https://..."); layout.addView(url);
  mode = new Spinner(this); mode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"MP3","Best audio","Video MP4"})); layout.addView(mode);
  bitrate = new Spinner(this); bitrate.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"320","256","192","128","96","64"})); layout.addView(bitrate);
  download = new Button(this); download.setText("Download"); layout.addView(download);
  convert = new Button(this); convert.setText("Convert local video to MP3"); layout.addView(convert);
  update = new Button(this); update.setText("Update yt-dlp engine"); layout.addView(update);
  status = new TextView(this); layout.addView(status);
  ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.addView(layout); setContentView(scroll); accept(getIntent()); busy(true);
  update.setOnClickListener(v -> {busy(true); worker.execute(() -> {try {refreshEngine();} catch(Exception e){report("Update failed: "+e.getMessage());} finally {runOnUiThread(() -> busy(false));}});});
  download.setOnClickListener(v -> start(null));
  convert.setOnClickListener(v -> { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("video/*"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,42); });
  worker.execute(() -> { try { YoutubeDL.getInstance().init(this); FFmpeg.getInstance().init(this); ready=true; try {refreshEngine();} catch(Exception e){report("Engine update failed: "+e.getMessage()+" — retry using Update yt-dlp engine");} } catch(Exception e){report(e.toString());} finally {runOnUiThread(() -> busy(!ready));} });
 }
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);accept(i);}
 private void accept(Intent i){if(Intent.ACTION_SEND.equals(i.getAction())) url.setText(i.getStringExtra(Intent.EXTRA_TEXT));}
 private void busy(boolean b){download.setEnabled(!b);convert.setEnabled(!b);update.setEnabled(!b);}
 private void refreshEngine() throws Exception {report("Updating yt-dlp engine..."); YoutubeDL.getInstance().updateYoutubeDL(this,YoutubeDL.UpdateChannel._NIGHTLY); report("Ready — yt-dlp "+YoutubeDL.getInstance().versionName(this));}
 private void report(String s){runOnUiThread(() -> status.setText(s));}
 @Override protected void onActivityResult(int r,int c,Intent i){super.onActivityResult(r,c,i);if(r==42&&c==RESULT_OK&&i!=null)start(i.getData());}
 private void start(Uri local){
  String link=url.getText().toString().trim();
  if(local==null && !(link.startsWith("https://")||link.startsWith("http://"))){report("Enter an HTTP(S) URL");return;}
  int selected=local==null?mode.getSelectedItemPosition():0;
  String rate=bitrate.getSelectedItem().toString();
  busy(true); report("Working...");
  worker.execute(() -> {
   File dir=null;
   try{
    dir=new File(getCacheDir(),"job-"+java.util.UUID.randomUUID()); if(!dir.mkdir())throw new IOException("Cannot create job directory");
    if(local!=null){
     File input=new File(dir,"input.mp4");
     try(InputStream in=getContentResolver().openInputStream(local);OutputStream out=new FileOutputStream(input)){if(in==null)throw new IOException("Cannot open file");copy(in,out);}
     File output=new File(dir,"converted.mp3");
     File ff=new File(getApplicationInfo().nativeLibraryDir,"libffmpeg.so");
     Process p=new ProcessBuilder(ff.getAbsolutePath(),"-nostdin","-y","-i",input.getAbsolutePath(),"-vn","-c:a","libmp3lame","-b:a",rate+"k",output.getAbsolutePath()).redirectErrorStream(true).start();
     try(InputStream in=p.getInputStream()){byte[] buf=new byte[8192];while(in.read(buf)!=-1){}}
     if(p.waitFor()!=0||!output.isFile()||output.length()==0)throw new IOException("FFmpeg conversion failed");
     publish(output);
    }else{
     YoutubeDLRequest request=new YoutubeDLRequest(link);
     request.addOption("--no-playlist");request.addOption("--no-mtime");request.addOption("-o",new File(dir,"%(title).150B [%(id)s].%(ext)s").getAbsolutePath());
     if(selected==0){request.addOption("-x");request.addOption("--audio-format","mp3");request.addOption("--audio-quality",rate+"K");}
     else if(selected==1){request.addOption("-f","bestaudio");}
     else {request.addOption("-f","bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]");request.addOption("--merge-output-format","mp4");}
     YoutubeDL.getInstance().execute(request);
     File[] outputs=dir.listFiles();int count=0;
     if(outputs!=null)for(File f:outputs)if(f.isFile()&&f.length()>0&&!f.getName().endsWith(".part")&&!f.getName().endsWith(".ytdl")){publish(f);count++;}
     if(count==0)throw new IOException("No output produced");
    }
    report("Done — saved to Downloads/MP3ify");
   }catch(Exception e){report("Error: "+e.getMessage());}
   finally{if(dir!=null){File[] fs=dir.listFiles();if(fs!=null)for(File f:fs)f.delete();dir.delete();}runOnUiThread(()->busy(false));}
  });
 }
 private void publish(File f)throws IOException{
  if(android.os.Build.VERSION.SDK_INT<29)throw new IOException("Export requires Android 10+");
  ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,f.getName());values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/MP3ify");values.put(MediaStore.MediaColumns.IS_PENDING,1);
  Uri dest=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(dest==null)throw new IOException("Cannot create download");
  try{try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Cannot write download");copy(in,out);}values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(dest,values,null,null);}
  catch(IOException|RuntimeException e){getContentResolver().delete(dest,null,null);throw e;}
 }
 private static void copy(InputStream in,OutputStream out)throws IOException{byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
}
