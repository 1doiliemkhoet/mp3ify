package io.mp3ify.android;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.lifecycle.*;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.data.repository.MusicLibraryRepositoryImpl;
import io.mp3ify.android.music.data.scanner.*;
import io.mp3ify.android.music.data.artwork.ArtworkCache;
import io.mp3ify.android.music.model.*;
import io.mp3ify.android.music.repository.MusicLibraryRepository;
import io.mp3ify.android.player.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

public final class MusicHomeActivity extends Activity implements LifecycleOwner {
 private final ExecutorService io=Executors.newFixedThreadPool(2);
 private final LifecycleRegistry lifecycle=new LifecycleRegistry(this);
 @Override public Lifecycle getLifecycle(){return lifecycle;}
 private MusicLibraryRepository library; private MusicScanner scanner; private ArtworkCache artwork; private PlayerEngine player;
 private LinearLayout root,body; private TextView miniName,miniArtist; private ImageView miniCover;
 private boolean dark; private String page="Home",tab="Songs",playlistId="",query="";
 private List<Track> tracks=new ArrayList<>(),queue=new ArrayList<>(); private List<Album> albums=new ArrayList<>();
 private List<Artist> artists=new ArrayList<>(); private List<Playlist> playlists=new ArrayList<>();
 private Track current; private PlaybackState state=PlaybackState.IDLE; private long position,duration;
 private boolean shuffle; private RepeatMode repeat=RepeatMode.OFF; private static final int AUDIO=51;
 @Override public void onCreate(Bundle b){super.onCreate(b);lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);dark=getPreferences(0).getBoolean("dark",true);
  getWindow().setStatusBarColor(c("bg"));getWindow().setNavigationBarColor(c("surface"));
  MusicDatabase db=MusicDatabase.getInstance(this);library=new MusicLibraryRepositoryImpl(db);scanner=new MusicScanner(this,db);artwork=new ArtworkCache(this);player=PlayerEngine.connect(this,library);
  library.observeTracks().observe(this,v->{tracks=safe(v);render();});library.observeAlbums().observe(this,v->{albums=safe(v);render();});
  library.observeArtists().observe(this,v->{artists=safe(v);render();});library.observePlaylists().observe(this,v->{playlists=safe(v);render();});
  player.currentTrack().observe(this,v->{current=v;mini();if(page.equals("Now Playing"))render();});
  player.playbackState().observe(this,v->{state=v==null?PlaybackState.IDLE:v;mini();});
  player.currentPosition().observe(this,v->position=v==null?0:v);player.duration().observe(this,v->duration=v==null?0:v);
  player.queue().observe(this,v->{queue=safe(v);if(page.equals("Queue"))render();});
  player.shuffleEnabled().observe(this,v->shuffle=Boolean.TRUE.equals(v));player.repeatMode().observe(this,v->repeat=v==null?RepeatMode.OFF:v);
  player.playbackError().observe(this,v->{if(v!=null)toast(v);});
  shell();if(scanner.hasReadPermission())scanIfEmpty();else requestAudio();
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},52);
 }
 @Override protected void onStart(){super.onStart();lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START);}
 @Override protected void onResume(){super.onResume();lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);}
 @Override protected void onPause(){lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE);super.onPause();}
 @Override protected void onStop(){lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP);super.onStop();}
 private void shell(){root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(c("bg"));body=new LinearLayout(this);body.setOrientation(1);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout bar=new LinearLayout(this);bar.setPadding(dp(12),dp(8),dp(12),dp(8));bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackground(round("surface",16));
  miniCover=new ImageView(this);miniCover.setImageResource(android.R.drawable.ic_media_play);bar.addView(miniCover,new LinearLayout.LayoutParams(dp(42),dp(42)));
  LinearLayout meta=new LinearLayout(this);meta.setOrientation(1);meta.setPadding(dp(10),0,0,0);miniName=txt("Nothing playing",14,true,"text");miniArtist=txt("Choose music from your library",11,false,"muted");meta.addView(miniName);meta.addView(miniArtist);bar.addView(meta,new LinearLayout.LayoutParams(0,-2,1));
  Button toggle=btn("▶");toggle.setOnClickListener(v->toggle());bar.addView(toggle);bar.setOnClickListener(v->{page="Now Playing";render();});root.addView(bar);
  LinearLayout nav=new LinearLayout(this);nav.setBackgroundColor(c("surface"));for(String s:new String[]{"Home","Search","Library","Settings"}){TextView t=txt(s,12,true,"muted");t.setGravity(Gravity.CENTER);t.setPadding(dp(6),dp(14),dp(6),dp(14));nav.addView(t,new LinearLayout.LayoutParams(0,-2,1));t.setOnClickListener(v->{page=s;render();});}root.addView(nav);setContentView(root);render();}
 private void render(){if(body==null)return;body.removeAllViews();if(page.equals("Home"))home();else if(page.equals("Search"))search();else if(page.equals("Library"))libraryPage();else if(page.equals("Now Playing"))nowPlaying();else if(page.equals("Queue"))queuePage();else if(page.equals("Playlist"))playlistPage();else settings();}
 private LinearLayout page(){LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(18),dp(18),dp(16));return p;}
 private void home(){LinearLayout p=page();ScrollView s=new ScrollView(this);s.addView(p);body.addView(s);p.addView(txt("YOUR MUSIC",11,true,"accent"));p.addView(txt("Good evening.",28,true,"text"));
  LinearLayout quick=new LinearLayout(this);for(String x:new String[]{"All songs","Favorites","Playlists"}){Button b=btn(x);quick.addView(b,new LinearLayout.LayoutParams(0,dp(46),1));b.setOnClickListener(v->{page="Library";tab=x.equals("All songs")?"Songs":x;render();});}p.addView(quick);
  heading(p,"Your songs","From your device");rows(p,tracks.subList(0,Math.min(8,tracks.size())));
  heading(p,"Albums","Your collection");for(Album a:albums)addRow(p,"▧",a.title,a.artist,()->playAlbum(a));
  heading(p,"Artists","Browse your library");for(Artist a:artists)addRow(p,"♫",a.name,"Artist",()->{library.observeTracksByArtist(a.id).observe(this,v->{if(v!=null){player.playQueue(v,0);page="Now Playing";render();}});});
  heading(p,"Playlists","Made by you");for(Playlist a:playlists)addRow(p,"▤",a.name,"Open playlist",()->openPlaylist(a));
  if(tracks.isEmpty())empty(p,"Your library is empty","Grant music access and scan your device.","Scan music",this::requestAudio);
  Button dl=btn("Open downloader");dl.setOnClickListener(v->startActivity(new Intent(this,MainActivity.class)));p.addView(dl);
 }
 private void libraryPage(){LinearLayout p=page();body.addView(p);p.addView(txt("Your Library",27,true,"text"));LinearLayout tabs=new LinearLayout(this);
  for(String x:new String[]{"Songs","Artists","Albums","Playlists","Favorites"}){Button b=btn(x);tabs.addView(b,new LinearLayout.LayoutParams(0,dp(42),1));b.setOnClickListener(v->{tab=x;render();});}p.addView(tabs);
  ScrollView sc=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(1);sc.addView(list);p.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
  if(tab.equals("Songs"))rows(list,tracks);else if(tab.equals("Albums"))for(Album a:albums)addRow(list,"▧",a.title,a.artist,()->playAlbum(a));
  else if(tab.equals("Artists"))for(Artist a:artists)addRow(list,"♫",a.name,"Artist",()->library.observeTracksByArtist(a.id).observe(this,v->{if(v!=null)player.playQueue(v,0);}));
  else if(tab.equals("Playlists")||tab.equals("Favorites")){if(tab.equals("Playlists"))for(Playlist a:playlists)addRow(list,"▤",a.name,"Playlist",()->openPlaylist(a));else library.observeFavorites().observe(this,v->{list.removeAllViews();rows(list,safe(v));});}
  if(list.getChildCount()==0)empty(list,"Nothing here yet","Scan music or create a playlist.","Scan music",this::scan);
  Button create=btn("＋  Create playlist");create.setOnClickListener(v->createPlaylist());p.addView(create);
 }
 private void search(){LinearLayout p=page();body.addView(p);p.addView(txt("Search",27,true,"text"));EditText input=new EditText(this);input.setSingleLine();input.setTextColor(c("text"));input.setHintTextColor(c("muted"));input.setHint("Songs, artists, albums");input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);input.setText(query);p.addView(input);
  ScrollView sc=new ScrollView(this);LinearLayout results=new LinearLayout(this);results.setOrientation(1);sc.addView(results);p.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
  input.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString();results.removeAllViews();if(!query.trim().isEmpty())library.searchTracks(query,100).observe(MusicHomeActivity.this,v->{results.removeAllViews();rows(results,safe(v));if(v==null||v.isEmpty())empty(results,"No results","Try a different search.",null,null);});}public void afterTextChanged(android.text.Editable e){}});
 }
 private void nowPlaying(){LinearLayout p=page();p.setGravity(Gravity.CENTER_HORIZONTAL);body.addView(p);if(current==null){empty(p,"Nothing playing","Pick a song from your library.","Browse library",()->{page="Library";render();});return;}
  ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackground(round("surface",20));p.addView(cover,new LinearLayout.LayoutParams(dp(250),dp(250)));art(current,cover);
  p.addView(txt(current.title,23,true,"text"));p.addView(txt(val(current.artist,"Unknown artist")+" · "+val(current.album,"Unknown album"),13,false,"muted"));
  SeekBar seek=new SeekBar(this);seek.setMax((int)Math.max(1,duration));seek.setProgress((int)Math.min(position,duration));p.addView(seek,new LinearLayout.LayoutParams(-1,-2));seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean u){}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){player.seekTo(b.getProgress());}});
  LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);for(String x:new String[]{shuffle?"Shuffle on":"Shuffle","⏮",state==PlaybackState.PLAYING?"Ⅱ":"▶","⏭","Repeat "+repeat}){Button b=btn(x);controls.addView(b);b.setOnClickListener(v->{if(x.startsWith("Shuffle"))player.setShuffle(!shuffle);else if(x.equals("⏮"))player.previous();else if(x.equals("⏭"))player.next();else if(x.equals("Ⅱ")||x.equals("▶"))toggle();else player.setRepeatMode(repeat==RepeatMode.OFF?RepeatMode.ALL:repeat==RepeatMode.ALL?RepeatMode.ONE:RepeatMode.OFF);});}p.addView(controls);
  LinearLayout extras=new LinearLayout(this);Button fav=btn("♡ Favorite");fav.setOnClickListener(v->library.setFavorite(current.id,true).thenRun(()->runOnUiThread(()->toast("Added to favorites"))));extras.addView(fav);Button q=btn("Queue");q.setOnClickListener(v->{page="Queue";render();});extras.addView(q);p.addView(extras);
 }
 private void queuePage(){LinearLayout p=page();body.addView(p);p.addView(txt("Up next",27,true,"text"));Button clear=btn("Clear queue");clear.setOnClickListener(v->player.clearQueue());p.addView(clear);ScrollView sc=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(1);sc.addView(list);p.addView(sc,new LinearLayout.LayoutParams(-1,0,1));for(int i=0;i<queue.size();i++){Track t=queue.get(i);final int index=i;LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView name=txt((current!=null&&current.id.equals(t.id)?"♫  ":"♪  ")+t.title,14,true,"text");row.addView(name,new LinearLayout.LayoutParams(0,dp(48),1));Button remove=btn("Remove");remove.setOnClickListener(v->player.removeFromQueue(t.id));row.addView(remove);row.setOnClickListener(v->player.playQueue(queue,index));list.addView(row);}if(queue.isEmpty())empty(list,"Queue is empty","Start playing music to fill your queue.",null,null);}
 private void playlistPage(){LinearLayout p=page();body.addView(p);Playlist chosen=null;for(Playlist x:playlists)if(x.id.equals(playlistId))chosen=x;if(chosen==null){empty(p,"Playlist unavailable","This playlist may have been deleted.",null,null);return;}final String id=chosen.id;p.addView(txt(chosen.name,27,true,"text"));Button play=btn("▶ Play all");play.setOnClickListener(v->library.observeTracksByPlaylist(id).observe(this,x->{if(x!=null&&!x.isEmpty())player.playQueue(x,0);}));p.addView(play);Button shuffleBtn=btn("Shuffle play");shuffleBtn.setOnClickListener(v->library.observeTracksByPlaylist(id).observe(this,x->{if(x!=null&&!x.isEmpty()){player.playQueue(x,0);player.setShuffle(true);}}));p.addView(shuffleBtn);Button manage=btn("＋ / − Manage songs");manage.setOnClickListener(v->library.observeTracksByPlaylist(id).observe(this,existing->{Set<String> selected=new HashSet<>();if(existing!=null)for(Track t:existing)selected.add(t.id);String[] labels=new String[tracks.size()];boolean[] checked=new boolean[tracks.size()];for(int i=0;i<tracks.size();i++){Track t=tracks.get(i);labels[i]=t.title+" — "+val(t.artist,"Unknown artist");checked[i]=selected.contains(t.id);}new AlertDialog.Builder(this).setTitle("Playlist tracks").setMultiChoiceItems(labels,checked,(dialog,which,isChecked)->checked[which]=isChecked).setNegativeButton("Cancel",null).setPositiveButton("Save",(dialog,which)->{for(int i=0;i<tracks.size();i++){Track t=tracks.get(i);if(checked[i]&&!selected.contains(t.id))library.addTrackToPlaylist(id,t.id);else if(!checked[i]&&selected.contains(t.id))library.removeTrackFromPlaylist(id,t.id);}toast("Playlist updated");}).show();}));p.addView(manage);library.observeTracksByPlaylist(id).observe(this,v->{if(v!=null){p.removeViews(4,p.getChildCount()-4);rows(p,v);}});}
 private void settings(){LinearLayout p=page();body.addView(p);p.addView(txt("Settings",27,true,"text"));addRow(p,"◐","Appearance",dark?"Dark":"Light",()->{dark=!dark;getPreferences(0).edit().putBoolean("dark",dark).apply();recreate();});addRow(p,"↻","Scan music library","Refresh MediaStore",this::scan);addRow(p,"♫","Music Sources","Connect folders and sync",()->startActivity(new Intent(this,MusicSourcesActivity.class)));addRow(p,"▣","Music permission",scanner.hasReadPermission()?"Allowed":"Not granted",this::requestAudio);addRow(p,"↓","Downloader","Import and convert audio",()->startActivity(new Intent(this,MainActivity.class)));addRow(p,"ⓘ","About MP3fy","Version 0.1.0",()->new AlertDialog.Builder(this).setTitle("MP3fy").setMessage("Personal music, privately.").setPositiveButton("OK",null).show());}
 private void rows(LinearLayout p,List<Track> items){for(Track t:items){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);ImageView art=new ImageView(this);art.setBackground(round("surface",8));art.setImageResource(android.R.drawable.ic_media_play);row.addView(art,new LinearLayout.LayoutParams(dp(46),dp(46)));art(t,art);LinearLayout meta=new LinearLayout(this);meta.setOrientation(1);meta.setPadding(dp(10),0,0,0);meta.addView(txt(t.title,14,true,"text"));meta.addView(txt(val(t.artist,"Unknown artist")+" · "+time(t.durationMs),12,false,"muted"));row.addView(meta,new LinearLayout.LayoutParams(0,-2,1));TextView plus=txt("＋",20,true,"accent");row.addView(plus);plus.setOnClickListener(v->player.addToQueue(t));row.setOnClickListener(v->{player.playQueue(items,items.indexOf(t));page="Now Playing";render();});row.setOnLongClickListener(v->{player.playNext(t);toast("Added to play next");return true;});p.addView(row);}}
 private void addRow(LinearLayout p,String icon,String title,String sub,Runnable run){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(0,dp(9),0,dp(9));TextView g=txt(icon,22,true,"accent");r.addView(g,new LinearLayout.LayoutParams(dp(46),dp(46)));LinearLayout m=new LinearLayout(this);m.setOrientation(1);m.setPadding(dp(10),0,0,0);m.addView(txt(title,14,true,"text"));m.addView(txt(val(sub,""),12,false,"muted"));r.addView(m,new LinearLayout.LayoutParams(0,-2,1));r.setOnClickListener(v->run.run());p.addView(r);}
 private void heading(LinearLayout p,String title,String sub){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);l.addView(txt(title,19,true,"text"),new LinearLayout.LayoutParams(0,-2,1));l.addView(txt(sub,11,false,"muted"));p.addView(l);}
 private void empty(LinearLayout p,String title,String message,String action,Runnable run){LinearLayout box=new LinearLayout(this);box.setGravity(Gravity.CENTER);box.setOrientation(1);box.setPadding(dp(18),dp(28),dp(18),dp(28));box.addView(txt("♫",34,true,"accent"));box.addView(txt(title,18,true,"text"));TextView m=txt(message,13,false,"muted");m.setGravity(Gravity.CENTER);box.addView(m);if(action!=null){Button b=btn(action);b.setOnClickListener(v->{if(run!=null)run.run();});box.addView(b);}p.addView(box);}
 private TextView txt(String s,int size,boolean bold,String tone){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(c(tone));if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private Button btn(String s){Button b=new Button(this);b.setText(s);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(c("text"));b.setBackground(round("surface",12));return b;}
 private GradientDrawable round(String tone,int radius){GradientDrawable d=new GradientDrawable();d.setColor(c(tone));d.setCornerRadius(dp(radius));return d;}
 private int c(String x){if(x.equals("accent"))return 0xff20d69a;if(x.equals("muted"))return dark?0xff9ba9a3:0xff69766f;if(x.equals("surface"))return dark?0xff202a26:0xffeaf0ec;if(x.equals("bg"))return dark?0xff101713:0xfff7faf8;return dark?0xfff0f5f1:0xff15201a;}
 private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private void mini(){if(miniName==null)return;miniName.setText(current==null?"Nothing playing":current.title);miniArtist.setText(current==null?"Choose from your library":val(current.artist,"Unknown artist"));}
 private void toggle(){if(state==PlaybackState.PLAYING)player.pause();else if(current!=null)player.resume();else if(!tracks.isEmpty())player.playQueue(tracks,0);}
 private void playAlbum(Album a){library.observeTracksByAlbum(a.id).observe(this,v->{if(v!=null&&!v.isEmpty()){player.playQueue(v,0);page="Now Playing";render();}});}
 private void openPlaylist(Playlist p){playlistId=p.id;page="Playlist";render();}
 private void createPlaylist(){EditText e=new EditText(this);e.setHint("Playlist name");new AlertDialog.Builder(this).setTitle("New playlist").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Create",(d,w)->library.createPlaylist(e.getText().toString()).thenAccept(id->runOnUiThread(()->{playlistId=id;page="Playlist";render();})).exceptionally(err->{runOnUiThread(()->toast(err.getMessage()));return null;})).show();}
 private void requestAudio(){String perm=MusicScanner.requiredReadPermission();if(checkSelfPermission(perm)==PackageManager.PERMISSION_GRANTED){scan();return;}requestPermissions(new String[]{perm},AUDIO);}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==AUDIO){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)scan();else toast("Music access is needed to display your library.");}}
 private void scanIfEmpty(){if(tracks.isEmpty())scan();}
 private void scan(){if(!scanner.hasReadPermission()){requestAudio();return;}io.execute(()->{ScanResult r=scanner.scan();runOnUiThread(()->toast(r.complete?"Library scanned · "+r.tracksFound+" tracks":r.permissionDenied?"Permission denied":"Scan failed: "+r.error));});}
 private void art(Track t,ImageView v){io.execute(()->{try{File f=artwork.getCachedArtwork(t);if(f!=null)runOnUiThread(()->{if(!isFinishing())v.setImageURI(android.net.Uri.fromFile(f));});}catch(Exception ignored){}});}
 private void toast(String s){Toast.makeText(this,s==null?"Action failed":s,Toast.LENGTH_SHORT).show();}
 private static String val(String s,String d){return s==null||s.trim().isEmpty()?d:s;}
 private static <T> List<T> safe(List<T> l){return l==null?new ArrayList<>():new ArrayList<>(l);}
 private static String time(long ms){long n=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",n/60,n%60);}
 @Override protected void onDestroy(){lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);super.onDestroy();io.shutdown();if(player!=null)player.close();}
}
