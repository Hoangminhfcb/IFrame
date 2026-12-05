package nuts.deez.photoframeslideshow;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.KeyPairGeneratorSpec;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URI;
import java.math.BigInteger;
import java.security.KeyStore;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.Calendar;
import java.util.Date;
import javax.crypto.Cipher;
import javax.security.auth.x500.X500Principal;

final class ImmichConfig {
    static final int CACHE_MB = 4096;
    String server, key, albums, excluded, people, tags, since, until;
    boolean favorites, memories, videos, offlineOnly;
    String memoryMode;
    int rating, syncMinutes, memoryDays, memoryInterval;
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("Immich", Context.MODE_PRIVATE); }
    static boolean selected(Context c) { return "immich".equals(FramePreferences.get(c).getString("mediaSource", "all")); }
    static ImmichConfig load(Context c) {
        SharedPreferences p = prefs(c);
        ImmichConfig s = new ImmichConfig();
        s.server = p.getString("server", "https://photos.zanis.id.vn");
        try { s.key = crypt(c, p.getString("key", ""), false); } catch (Exception e) { s.key = ""; }
        s.albums=p.getString("albums", ""); s.excluded=p.getString("excluded", "");
        s.people=p.getString("people", ""); s.tags=p.getString("tags", "");
        s.since=p.getString("since", ""); s.until=p.getString("until", "");
        s.favorites=p.getBoolean("favorites", false); s.memories=p.getBoolean("memories", false);
        s.memoryMode=p.getString("memoryMode", s.memories ? "only" : "off");
        s.memoryDays=p.getInt("memoryDays",0); s.memoryInterval=p.getInt("memoryInterval",5);
        s.offlineOnly=p.getBoolean("offlineOnly",false);
        s.rating=p.getInt("rating", 0); s.syncMinutes=p.getInt("syncMinutes", 30);
        s.videos=FramePreferences.get(c).getBoolean("includeVideos", true);
        return s;
    }
    void save(Context c) throws Exception {
        base();
        if (key.trim().isEmpty() || key.getBytes("UTF-8").length>190) throw new IllegalArgumentException("Invalid API key");
        prefs(c).edit().putString("server",server).putString("key",crypt(c,key,true))
            .putString("albums",albums).putString("excluded",excluded).putString("people",people).putString("tags",tags)
            .putString("since",since).putString("until",until).putBoolean("favorites",favorites).putBoolean("memories",memories)
            .putString("memoryMode",memoryMode).putInt("memoryDays",memoryDays).putInt("memoryInterval",memoryInterval)
            .putBoolean("offlineOnly",offlineOnly).remove("showStatus").remove("diskMb")
            .putInt("rating",rating).putInt("syncMinutes",syncMinutes)
            .putLong("revision",System.currentTimeMillis()).apply();
        FramePreferences.get(c).edit().putLong("mediaRevision",System.currentTimeMillis()).apply();
    }
    String base() {
        try {
            URI u = new URI(server.trim().replaceAll("/+$", ""));
            if (!("https".equals(u.getScheme()) || "http".equals(u.getScheme())) || u.getHost()==null || u.getUserInfo()!=null || u.getQuery()!=null || u.getFragment()!=null) throw new Exception();
            return u.toString().endsWith("/api") ? u.toString() : u + "/api";
        } catch (Exception e) { throw new IllegalArgumentException("Invalid Immich server URL"); }
    }
    String scope() throws Exception { return hash(base()+"|"+hash(key)+"|"+filter().toString()); }
    boolean memoriesEnabled() { return !"off".equals(memoryMode); }
    static String hash(String s) throws Exception {
        StringBuilder result=new StringBuilder();
        for(byte b: MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"))) result.append(String.format(java.util.Locale.US,"%02x",b&255));
        return result.toString();
    }
    static JSONArray ids(String value) {
        JSONArray result=new JSONArray();
        for(String id:value.split(",")) if(!id.trim().isEmpty()) result.put(id.trim());
        return result;
    }
    JSONObject filter() throws Exception {
        JSONObject f=new JSONObject().put("type",new JSONObject().put("in",new JSONArray(videos ? "[\"IMAGE\",\"VIDEO\"]" : "[\"IMAGE\"]")))
            .put("visibility",new JSONObject().put("eq","timeline")).put("trashedAt",new JSONObject().put("eq",JSONObject.NULL));
        JSONObject a=new JSONObject();
        if(ids(albums).length()>0) a.put("any",ids(albums));
        if(ids(excluded).length()>0) a.put("none",ids(excluded));
        if(a.length()>0) f.put("albumIds",a);
        if(ids(people).length()>0) f.put("personIds",new JSONObject().put("any",ids(people)));
        if(ids(tags).length()>0) f.put("tagIds",new JSONObject().put("any",ids(tags)));
        if(favorites) f.put("isFavorite",new JSONObject().put("eq",true));
        if(rating>0) f.put("rating",new JSONObject().put("gte",rating));
        JSONObject date=new JSONObject();
        if(!since.isEmpty()) date.put("gte",since+"T00:00:00Z");
        if(!until.isEmpty()) date.put("lte",until+"T23:59:59.999Z");
        if(date.length()>0) f.put("takenAt",date);
        return f;
    }
    @SuppressWarnings("deprecation") private static String crypt(Context c,String value,boolean encrypt) throws Exception {
        if(value.isEmpty()) return "";
        String alias="iframe.immich";
        KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        if(encrypt&&!store.containsAlias(alias)) {
            Calendar end=Calendar.getInstance();end.add(Calendar.YEAR,30);
            KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            gen.initialize(new KeyPairGeneratorSpec.Builder(c).setAlias(alias).setSubject(new X500Principal("CN=IFrame"))
                .setSerialNumber(BigInteger.ONE).setStartDate(new Date()).setEndDate(end.getTime()).setKeySize(2048).build());gen.generateKeyPair();
            store.load(null);
        }
        Cipher cipher=Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,encrypt?store.getCertificate(alias).getPublicKey():store.getKey(alias,null));
        return encrypt?Base64.encodeToString(cipher.doFinal(value.getBytes("UTF-8")),Base64.NO_WRAP):new String(cipher.doFinal(Base64.decode(value,Base64.NO_WRAP)),"UTF-8");
    }
}
