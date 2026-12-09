package io.mp3ify.android.music.source;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Small persistent registry. Android URI grants remain owned by ContentResolver. */
public final class MusicSourceRegistry {
    private static final String PREFS="music_sources_v1", KEY="sources";
    private final SharedPreferences prefs;
    public MusicSourceRegistry(Context context) { prefs=context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE); }

    public synchronized List<MusicSourceRecord> all() {
        List<MusicSourceRecord> out=new ArrayList<>();
        try {
            JSONArray a=new JSONArray(prefs.getString(KEY,"[]"));
            for(int i=0;i<a.length();i++) try { out.add(MusicSourceRecord.fromJson(a.getJSONObject(i))); } catch(Exception ignored) {}
        } catch(JSONException ignored) {}
        return Collections.unmodifiableList(out);
    }
    public synchronized MusicSourceRecord addFolder(String displayName, Uri treeUri) {
        if(treeUri==null) throw new IllegalArgumentException("Folder URI is required");
        String value=treeUri.toString();
        String id=sha256(value);
        for(MusicSourceRecord r:all()) if(r.id.equals(id)) return r;
        MusicSourceRecord record=new MusicSourceRecord(id,"saf_tree",displayName,value);
        List<MusicSourceRecord> next=new ArrayList<>(all()); next.add(record); save(next); return record;
    }
    public synchronized boolean remove(String id) {
        List<MusicSourceRecord> next=new ArrayList<>(all()); boolean changed=next.removeIf(r->r.id.equals(id));
        if(changed) save(next); return changed;
    }
    private void save(List<MusicSourceRecord> records) {
        JSONArray a=new JSONArray();
        try { for(MusicSourceRecord r:records) a.put(r.toJson()); }
        catch(JSONException e) { throw new IllegalStateException("Cannot encode source registry",e); }
        if(!prefs.edit().putString(KEY,a.toString()).commit()) throw new IllegalStateException("Cannot persist source registry");
    }
    public static String sha256(String value) {
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder b=new StringBuilder(); for(byte x:bytes)b.append(String.format(Locale.ROOT,"%02x",x)); return b.toString();
        } catch(Exception e) { throw new IllegalStateException(e); }
    }
    public static String trackId(String documentUri) { return sha256("saf-track:"+documentUri); }
    public static String volume(String sourceId) { return namespace("saf_tree",sourceId); }
    public static String namespace(String type,String sourceId) {
        if(MusicSourceRecord.blank(type)||MusicSourceRecord.blank(sourceId)) throw new IllegalArgumentException("Source type and ID are required");
        return "source:"+type+":"+sourceId;
    }
}
