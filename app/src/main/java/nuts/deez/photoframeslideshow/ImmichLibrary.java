package nuts.deez.photoframeslideshow;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.BitmapFactory;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Direct Immich source adapter. The existing slideshow consumes only its durable local files. */
final class ImmichLibrary {
    interface Progress { void update(List<String> files,String status); }
    private static final Object DISK_LOCK=new Object();
    private final Context context;
    private final ImmichConfig config;
    private final File root,media,base;
    private final ImmichApi api;
    ImmichLibrary(Context context,ImmichConfig config) throws Exception {
        this.context=context.getApplicationContext();this.config=config;api=new ImmichApi(config);
        base=new File(context.getFilesDir(),"immich");root=new File(base,config.scope());media=new File(root,"media");
        if(!media.isDirectory()&&!media.mkdirs()) throw new IOException("Cannot open Immich cache");
    }
    private static boolean video(JSONObject a){return "VIDEO".equals(a.optString("type"));}
    private File file(JSONObject a) throws Exception {return new File(media,a.getString("id")+"-"+ImmichConfig.hash(a.optString("updatedAt")).substring(0,12)+(video(a)?".mp4":".jpg"));}
    private SQLiteDatabase db() {
        SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(new File(root,"catalog.db"),null);
        db.execSQL("CREATE TABLE IF NOT EXISTS assets (id TEXT PRIMARY KEY,data TEXT NOT NULL,position INTEGER NOT NULL)");return db;
    }
    private boolean eligible(JSONObject a) {
        if(!config.videos&&video(a))return false;
        if(!config.memories)return true;
        String date=a.optString("localDateTime",a.optString("fileCreatedAt",""));
        String today=new SimpleDateFormat("MM-dd",Locale.US).format(new Date());
        return date.length()>=10&&date.substring(5,10).equals(today)&&date.substring(0,4).compareTo(new SimpleDateFormat("yyyy",Locale.US).format(new Date()))<0;
    }
    List<String> cached() throws Exception {
        List<String> result=new ArrayList<>();
        try(SQLiteDatabase db=db();Cursor rows=db.rawQuery("SELECT data FROM assets ORDER BY position",null)) {
            while(rows.moveToNext()&&!Thread.currentThread().isInterrupted()) {
                JSONObject asset=new JSONObject(rows.getString(0));File f=file(asset);
                if(eligible(asset)&&f.isFile()&&f.length()>0)result.add(f.getAbsolutePath());
            }
        }
        return result;
    }
    List<String> scan(Progress progress) throws Exception {
        List<String> existing=cached();progress.update(existing,context.getString(R.string.immich_cached,existing.size()));
        if(config.key.isEmpty()) {progress.update(existing,context.getString(R.string.immich_configure_first));return existing;}
        try {
            long age=System.currentTimeMillis()-new File(root,"last-sync").lastModified();
            if(age>config.syncMinutes*60000L||new File(root,"last-sync").lastModified()==0) sync();
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int downloaded=0,position=ImmichConfig.prefs(context).getInt("cursor-"+root.getName(),0),last=position;
            boolean all=ImmichConfig.prefs(context).getBoolean("downloadAll",false);
            try(SQLiteDatabase db=db()) {
                int total;try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM assets",null)){c.moveToFirst();total=c.getInt(0);}
                if(position>=total)position=0;
                // Resume around the catalog instead of repeatedly downloading only its first page.
                try(Cursor rows=db.rawQuery("SELECT data,position FROM assets ORDER BY CASE WHEN position>=? THEN 0 ELSE 1 END,position",new String[]{String.valueOf(position)})) {
                    int visited=0;
                    while(rows.moveToNext()&&!Thread.currentThread().isInterrupted()) {
                        JSONObject asset=new JSONObject(rows.getString(0));last=rows.getInt(1)+1;visited++;
                        if(!eligible(asset))continue;
                        if(!file(asset).isFile()) {
                            if(all&&currentBytes()>=config.diskMb*1048576L)break;
                            ensure(asset,!all);downloaded++;
                            if(downloaded%4==1)progress.update(cached(),context.getString(R.string.immich_downloading,downloaded));
                        }
                        if(!all&&downloaded>=32)break;
                    }
                }
            }
            ImmichConfig.prefs(context).edit().putInt("cursor-"+root.getName(),last).putBoolean("downloadAll",false).apply();
            List<String> ready=cached();progress.update(ready,context.getString(R.string.immich_cached,ready.size()));return ready;
        }catch(Exception e){
            if(Thread.currentThread().isInterrupted()||e instanceof InterruptedIOException)throw e;
            List<String> offline=cached();progress.update(offline,context.getString(R.string.immich_offline,offline.size())+" · "+e.getMessage());return offline;
        }
    }
    private void sync() throws Exception {
        try(SQLiteDatabase db=db()) {
            db.execSQL("CREATE TEMP TABLE incoming (id TEXT PRIMARY KEY,data TEXT NOT NULL,position INTEGER NOT NULL)");
            String cursor=null;Set<String> seen=new HashSet<>();int position=0;
            do {
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                JSONObject response=api.search(cursor);JSONArray assets=response.getJSONArray("items");
                db.beginTransaction();
                try {
                    for(int i=0;i<assets.length();i++) {
                        JSONObject a=assets.getJSONObject(i);String id=a.getString("id");
                        if(!id.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))throw new IOException("Invalid asset ID");
                        db.execSQL("INSERT OR REPLACE INTO incoming VALUES(?,?,?)",new Object[]{id,a.toString(),position++});
                    }
                    db.setTransactionSuccessful();
                }finally{db.endTransaction();}
                cursor=response.isNull("nextCursor")?null:response.optString("nextCursor",null);
                if(cursor!=null&&!cursor.isEmpty()&&!seen.add(cursor))throw new IOException("Repeated Immich cursor");
            }while(cursor!=null&&!cursor.isEmpty());
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            db.beginTransaction();try{db.execSQL("DELETE FROM assets");db.execSQL("INSERT INTO assets SELECT * FROM incoming");db.setTransactionSuccessful();}finally{db.endTransaction();}
            new File(root,"last-sync").createNewFile();new File(root,"last-sync").setLastModified(System.currentTimeMillis());
            Set<String> valid=new HashSet<>();try(Cursor rows=db.rawQuery("SELECT data FROM assets",null)){while(rows.moveToNext())valid.add(file(new JSONObject(rows.getString(0))).getName());}
            synchronized(DISK_LOCK) {File[] old=media.listFiles();if(old!=null)for(File f:old)if(!f.getName().endsWith(".json")&&!valid.contains(f.getName())){f.delete();new File(f+".json").delete();}}
        }
    }
    private long currentBytes(){long size=0;File[] fs=media.listFiles();if(fs!=null)for(File f:fs)size+=f.length();return size;}
    private void ensure(JSONObject asset,boolean evict) throws Exception {
        synchronized(DISK_LOCK) {
            File target=file(asset);if(target.isFile())return;
            long quota=config.diskMb*1048576L,max=Math.min(quota,Math.min(video(asset)?150L<<20:32L<<20,media.getUsableSpace()-(128L<<20)));
            if(max<=0)throw new IOException(context.getString(R.string.immich_storage_full));
            File temp=File.createTempFile("download-",".part",media);
            try {
                api.download(asset,temp,max);
                if(!video(asset)) {BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(temp.getPath(),bounds);if(bounds.outWidth<=0||bounds.outHeight<=0)throw new IOException("Invalid image response");}
                if(!evict&&currentBytes()-temp.length()+temp.length()>quota)throw new IOException(context.getString(R.string.immich_storage_full));
                if(!temp.renameTo(target))throw new IOException("Cannot save Immich cache");
                AtomicFile meta=new AtomicFile(new File(target+".json"));FileOutputStream out=meta.startWrite();
                try{out.write(asset.toString().getBytes("UTF-8"));meta.finishWrite(out);}catch(Exception e){meta.failWrite(out);throw e;}
                trim(quota,target);
            }finally{temp.delete();}
        }
    }
    private void trim(long quota,File protect) {
        List<File> candidates=new ArrayList<>();File[] scopes=base.listFiles();long total=0;
        if(scopes!=null)for(File scope:scopes){File[] files=new File(scope,"media").listFiles();if(files!=null)for(File f:files){total+=f.length();if(!f.equals(protect)&&!f.getName().endsWith(".json")&&!f.getName().endsWith(".part"))candidates.add(f);}}
        Collections.sort(candidates,(a,b)->{int x=Boolean.compare(a.getParentFile().equals(media),b.getParentFile().equals(media));return x!=0?x:Long.compare(a.lastModified(),b.lastModified());});
        for(File f:candidates)if(total>quota){File meta=new File(f+".json");long bytes=f.length()+meta.length();if(f.delete()){meta.delete();total-=bytes;}}
    }
    static String caption(Context c,String path) {
        if(!path.startsWith(new File(c.getFilesDir(),"immich").getAbsolutePath()+File.separator))return null;
        try {
            StringBuilder data=new StringBuilder();try(BufferedReader r=new BufferedReader(new FileReader(path+".json"))){String line;while((line=r.readLine())!=null)data.append(line);}
            JSONObject asset=new JSONObject(data.toString()),exif=asset.optJSONObject("exifInfo");
            List<String> parts=new ArrayList<>();String date=asset.optString("localDateTime",asset.optString("fileCreatedAt",""));if(date.length()>=10)parts.add(date.substring(0,10));
            parts.add(asset.optInt("width")+" × "+asset.optInt("height"));
            if(exif!=null)for(String key:new String[]{"description","city","country","model"})if(!exif.isNull(key)&&!exif.optString(key).isEmpty())parts.add(exif.optString(key));
            StringBuilder result=new StringBuilder();for(String part:parts){if(result.length()>0)result.append(" · ");result.append(part);}return result.toString();
        }catch(Exception e){return null;}
    }
}
