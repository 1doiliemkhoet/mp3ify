package io.mp3ify.android.music.source;

import org.json.JSONException;
import org.json.JSONObject;

/** Persistable source configuration; credentials are deliberately not stored here. */
public final class MusicSourceRecord {
    public final String id;
    public final String type;
    public final String name;
    public final String uri;

    public MusicSourceRecord(String id, String type, String name, String uri) {
        if (blank(id) || blank(type) || blank(name) || blank(uri)) throw new IllegalArgumentException("Source fields must not be empty");
        this.id=id; this.type=type; this.name=name; this.uri=uri;
    }
    JSONObject toJson() throws JSONException {
        JSONObject o=new JSONObject(); o.put("id",id); o.put("type",type); o.put("name",name); o.put("uri",uri); return o;
    }
    static MusicSourceRecord fromJson(JSONObject o) throws JSONException {
        return new MusicSourceRecord(o.getString("id"),o.getString("type"),o.getString("name"),o.getString("uri"));
    }
    static boolean blank(String s) { return s==null || s.trim().isEmpty(); }
}
