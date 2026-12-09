package io.mp3ify.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import io.mp3ify.android.music.data.db.MusicDatabase;
import io.mp3ify.android.music.source.*;
import java.util.List;

public final class MusicSourcesActivity extends Activity {
    private static final int PICK_FOLDER=401;
    private MusicSourceManager manager;
    private LinearLayout list;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        manager=new MusicSourceManager(this,MusicDatabase.getInstance(this));
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(24,24,24,24);
        TextView title=new TextView(this); title.setText("Music Sources"); title.setTextSize(26); root.addView(title);
        TextView help=new TextView(this); help.setText("Connect a folder you own or have permission to access. MP3fy stores the folder grant and plays audio through its content URI."); root.addView(help);
        Button add=new Button(this); add.setText("＋ Add folder"); root.addView(add); add.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,PICK_FOLDER);});
        ScrollView scroll=new ScrollView(this); list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);render();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=PICK_FOLDER||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try {
            String name=Uri.decode(uri.getLastPathSegment());
            manager.connectFolder(uri,name==null?"Selected folder":name);
            render();
        } catch(Exception e) { message("Could not connect folder: "+e.getMessage()); }
    }
    private void render() {
        list.removeAllViews();
        List<MusicSourceRecord> sources=manager.registry().all();
        if(sources.isEmpty()){TextView empty=new TextView(this);empty.setText("No sources connected yet.");list.addView(empty);return;}
        for(MusicSourceRecord source:sources) {
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(0,18,0,18);
            TextView name=new TextView(this);name.setText(source.name);name.setTextSize(18);row.addView(name);
            TextView detail=new TextView(this);detail.setText("Folder source · "+source.id.substring(0,8));row.addView(detail);
            LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.START);
            Button sync=new Button(this);sync.setText("Sync");actions.addView(sync);
            Button remove=new Button(this);remove.setText("Disconnect");actions.addView(remove);
            row.addView(actions);list.addView(row);
            sync.setOnClickListener(v->{
                sync.setEnabled(false);
                detail.setText("Syncing…");
                try {
                    manager.sync(source).whenComplete((result,failure)->runOnUiThread(()->{
                        sync.setEnabled(true);
                        if(isFinishing() || isDestroyed()) return;
                        if(failure!=null) {
                            Throwable cause=failure;
                            while(cause.getCause()!=null && cause.getCause()!=cause) cause=cause.getCause();
                            detail.setText("Sync failed · "+(cause.getMessage()==null?cause.getClass().getSimpleName():cause.getMessage()));
                        } else if(result==null) {
                            detail.setText("Sync failed · no result returned");
                        } else {
                            detail.setText(result.complete?"Available · "+result.imported+" tracks":"Unavailable · "+result.error);
                        }
                    }));
                } catch(RuntimeException failure) {
                    sync.setEnabled(true);
                    detail.setText("Sync failed · "+(failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage()));
                }
            });
            remove.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Disconnect source?").setMessage("Imported tracks from this folder will be removed from the library.").setNegativeButton("Cancel",null).setPositiveButton("Disconnect",(d,w)->manager.remove(source).thenRun(()->runOnUiThread(this::render))).show());
        }
    }
    private void message(String value){Toast.makeText(this,value,Toast.LENGTH_LONG).show();}
}
