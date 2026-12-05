package nuts.deez.photoframeslideshow;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;

final class ImmichApi {
    static final class HttpError extends IOException {
        final int status;
        HttpError(int status) { super("Immich HTTP " + status); this.status = status; }
    }
    static final class Unplayable extends IOException {
        Unplayable(String message) { super(message); }
    }
    private final ImmichConfig config;
    ImmichApi(ImmichConfig config) { this.config=config; }
    private HttpURLConnection open(String path,JSONObject body) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(config.base()+path).openConnection();
        c.setConnectTimeout(10000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("x-api-key",config.key);c.setRequestProperty("Accept","application/json");
        if(body!=null) {
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
        }
        return c;
    }
    private static void check(HttpURLConnection c) throws IOException {
        int status=c.getResponseCode();
        if(status<200||status>=300) throw new HttpError(status);
    }
    String json(String path,JSONObject body) throws Exception {
        HttpURLConnection c=open(path,body);
        try {
            check(c);StringBuilder text=new StringBuilder();
            try(BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))) {
                char[] buf=new char[8192];int n;while((n=in.read(buf))!=-1) {
                    if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    text.append(buf,0,n);
                }
            }
            return text.toString();
        } finally { c.disconnect(); }
    }
    JSONObject search(String cursor) throws Exception {
        JSONObject body=new JSONObject().put("size",500).put("withExif",true).put("withPeople",true).put("filter",config.filter())
            .put("orderBy",new JSONObject().put("field","fileCreatedAt").put("direction","desc"));
        if(cursor!=null&&!cursor.isEmpty()) body.put("cursor",cursor);
        return new JSONObject(json("/search/metadata",body)).getJSONObject("assets");
    }
    void ping() throws Exception {
        if(!"pong".equals(new JSONObject(json("/server/ping",null)).optString("res")))throw new IOException("Invalid Immich ping response");
    }
    List<String[]> options(String kind) throws Exception {
        List<String[]> options=new ArrayList<>();int page=1;boolean more;
        do {
            String raw=json("/"+kind+(kind.equals("people")?"?size=500&page="+page:""),null);
            JSONObject obj=kind.equals("people")?new JSONObject(raw):null;
            JSONArray items=obj==null?new JSONArray(raw):obj.getJSONArray("people");
            for(int i=0;i<items.length();i++) {JSONObject item=items.getJSONObject(i); options.add(new String[]{item.getString("id"),item.optString(kind.equals("albums")?"albumName":kind.equals("tags")?"value":"name","")});}
            more=obj!=null&&obj.optBoolean("hasNextPage");page++;
        }while(more&&!Thread.currentThread().isInterrupted());
        return options;
    }
    void download(JSONObject asset,File destination,long max) throws Exception {
        String id=asset.getString("id");
        if(!id.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) throw new IOException("Invalid asset ID");
        boolean video="VIDEO".equals(asset.optString("type"));
        HttpURLConnection c=open("/assets/"+id+(video?"/video/playback":"/thumbnail?size=preview"),null);
        try {
            check(c);int expected=c.getContentLength();
            if(expected>max) throw new Unplayable("Cache file limit reached");
            try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(destination)) {
                byte[] buf=new byte[32768];int n;long total=0;
                while((n=in.read(buf))!=-1) {
                    if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    total+=n;if(total>max) throw new Unplayable("Cache file limit reached");out.write(buf,0,n);
                }
                if(expected>=0&&total!=expected)throw new EOFException("Incomplete media response");
                if(total==0) throw new Unplayable("Empty media response");out.getFD().sync();
            }
        } finally {c.disconnect();}
    }
}
