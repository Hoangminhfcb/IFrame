package nuts.deez.photoframeslideshow;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;

/** Direct Immich source adapter. The existing slideshow consumes only its durable local files. */
final class ImmichLibrary {
    interface Progress { void update(List<String> files,String status); }
    private static final Object DISK_LOCK=new Object();
    private final Context context;
    private final ImmichConfig config;
    private final File root,media,base;
    private final ImmichApi api;
    private final Map<String,String> memoryLabels=new HashMap<>();
    private boolean noCachedMemories;
    private static final class StorageFull extends IOException {}
    ImmichLibrary(Context context,ImmichConfig config) throws Exception {
        this.context=AppLanguage.wrap(context.getApplicationContext());this.config=config;api=new ImmichApi(config);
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
        return config.videos||!video(a);
    }
    private ImmichMemories.Memory memory(JSONObject a) {
        if(!config.memoriesEnabled())return null;
        String date=a.optString("localDateTime","");
        if(date.isEmpty())date=a.optString("fileCreatedAt","");
        return ImmichMemories.match(date,Calendar.getInstance(),config.memoryDays);
    }
    Map<String,String> memoryLabels(){return new HashMap<>(memoryLabels);}
    private Map<String,File> readyFiles() {
        Map<String,File> ready=new HashMap<>();File[] files=media.listFiles();
        if(files!=null)for(File f:files)if((f.getName().endsWith(".jpg")||f.getName().endsWith(".mp4"))&&f.length()>0&&new File(f+".json").isFile()) {
            String id=f.getName().substring(0,Math.min(36,f.getName().length()));File old=ready.get(id);
            if(old==null||f.lastModified()>old.lastModified())ready.put(id,f);
        }
        return ready;
    }
    List<String> cached() throws Exception {
        List<String> result=new ArrayList<>();memoryLabels.clear();Map<String,File> ready=readyFiles();
        try(SQLiteDatabase db=db();Cursor rows=db.rawQuery("SELECT data FROM assets ORDER BY position",null);MediaSupport support=new MediaSupport(context)) {
            while(rows.moveToNext()&&!Thread.currentThread().isInterrupted()) {
                JSONObject asset=new JSONObject(rows.getString(0));File f=file(asset);
                if(!f.isFile()||f.length()==0||!new File(f+".json").isFile())f=ready.get(asset.getString("id"));
                if(eligible(asset)&&f!=null&&f.isFile()&&f.length()>0&&support.playable(f.getAbsolutePath())) {
                    String path=f.getAbsolutePath();result.add(path);
                    ImmichMemories.Memory m=memory(asset);
                    if(m!=null)memoryLabels.put(path,context.getString(m.daysAgo==0?R.string.immich_memory_today:R.string.immich_memory_recent,m.years,m.daysAgo));
                }
            }
        }
        noCachedMemories="only".equals(config.memoryMode)&&memoryLabels.isEmpty()&&!result.isEmpty();
        return result;
    }
    private String status(int message,int count) {
        String text=context.getString(message,count);
        return noCachedMemories?text+" · "+context.getString(R.string.immich_no_memories):text;
    }
    private void publish(Progress progress,List<String> files,String message) {
        ImmichConfig.prefs(context).edit().putString("status-"+root.getName(),message).putLong("statusAt-"+root.getName(),System.currentTimeMillis()).apply();
        android.util.Log.i("IFrameImmich",message);
        progress.update(files,message);
    }
    String cacheSummary() throws Exception {
        int count=cached().size();long updated=new File(root,"last-sync").lastModified();
        String summary=context.getString(R.string.immich_cache_summary,count,currentBytes()/1048576f,ImmichConfig.CACHE_MB,
            updated==0?context.getString(R.string.immich_never_synced):java.text.DateFormat.getDateTimeInstance().format(new Date(updated)));
        String latest=ImmichConfig.prefs(context).getString("status-"+root.getName(),"");
        long at=ImmichConfig.prefs(context).getLong("statusAt-"+root.getName(),0);
        return latest.isEmpty()?summary:summary+"\n"+context.getString(R.string.immich_latest_activity,java.text.DateFormat.getDateTimeInstance().format(new Date(at)),latest);
    }
    List<String> scan(Progress progress) throws Exception {
        synchronized(DISK_LOCK){trim(ImmichConfig.CACHE_MB*1048576L,null);}
        List<String> existing=cached();publish(progress,existing,status(config.offlineOnly?R.string.immich_offline_only_status:R.string.immich_checking,existing.size()));
        if(config.offlineOnly)return existing;
        if(config.key.isEmpty()) {publish(progress,existing,context.getString(R.string.immich_configure_first));return existing;}
        String retryKey="retry-"+root.getName(),cursorKey="cursor-"+root.getName();
        int downloaded=0,attempts=0,skipped=0;
        boolean all=ImmichConfig.prefs(context).getBoolean("downloadAll",false),full=false;
        try {
            long age=System.currentTimeMillis()-new File(root,"last-sync").lastModified();
            if(age>config.syncMinutes*60000L||new File(root,"last-sync").lastModified()==0||ImmichConfig.prefs(context).getBoolean(retryKey,false))sync();
            else api.ping();
            ImmichConfig.prefs(context).edit().putBoolean(retryKey,false).apply();
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int position=ImmichConfig.prefs(context).getInt(cursorKey,0);
            try(SQLiteDatabase db=db()) {
                int total;try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM assets",null)){c.moveToFirst();total=c.getInt(0);}
                if(position>=total)position=0;
                // First prepare memories, then continue the ordinary catalog from the saved position.
                for(int phase=0;phase<2&&!full;phase++) {
                try(Cursor rows=db.rawQuery("SELECT data,position FROM assets ORDER BY CASE WHEN position>=? THEN 0 ELSE 1 END,position",new String[]{String.valueOf(position)})) {
                    while(rows.moveToNext()&&!Thread.currentThread().isInterrupted()) {
                        JSONObject asset=new JSONObject(rows.getString(0));
                        if(!eligible(asset)||(memory(asset)!=null)!=(phase==0))continue;
                        File target=file(asset);
                        if(!target.isFile()||target.length()==0||!new File(target+".json").isFile()) {
                            String skipKey="skip-"+root.getName()+"-"+asset.getString("id");
                            if(ImmichConfig.prefs(context).getLong(skipKey,0)>System.currentTimeMillis())continue;
                            if(all&&currentBytes()>=ImmichConfig.CACHE_MB*1048576L){full=true;break;}
                            attempts++;
                            // Save even on a failed file so one bad asset cannot starve the remaining library.
                            ImmichConfig.prefs(context).edit().putInt(cursorKey,rows.getInt(1)+1).apply();
                            try {ensure(asset,!all);downloaded++;}
                            catch(ImmichApi.HttpError e){if(e.status==404||e.status==400||e.status==415){skipped++;ImmichConfig.prefs(context).edit().putLong(skipKey,System.currentTimeMillis()+3600000L).apply();}else throw e;}
                            catch(ImmichApi.Unplayable e){skipped++;ImmichConfig.prefs(context).edit().putLong(skipKey,System.currentTimeMillis()+3600000L).apply();}
                            if(downloaded%4==1)publish(progress,cached(),context.getString(R.string.immich_downloading,downloaded));
                        }
                        if((!all&&attempts>=32)||skipped>=32)break;
                    }
                }
                if((!all&&attempts>=32)||skipped>=32)break;
                }
            }
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            ImmichConfig.prefs(context).edit().putBoolean("downloadAll",false).apply();
            List<String> ready=cached();publish(progress,ready,status(R.string.immich_cached,ready.size())+(full?" · "+context.getString(R.string.immich_storage_full):skipped>0?" · "+context.getString(R.string.immich_skipped,skipped):""));return ready;
        }catch(Exception e){
            if(Thread.currentThread().isInterrupted())throw e;
            List<String> offline=cached();
            if(e instanceof StorageFull) {
                ImmichConfig.prefs(context).edit().putBoolean("downloadAll",false).apply();
                publish(progress,offline,status(R.string.immich_cached,offline.size())+" · "+context.getString(R.string.immich_storage_full));
            } else {
                ImmichConfig.prefs(context).edit().putBoolean(retryKey,true).apply();
                String detail=e instanceof ImmichApi.HttpError?" · HTTP "+((ImmichApi.HttpError)e).status:"";
                publish(progress,offline,status(R.string.immich_offline,offline.size())+detail);
            }
            return offline;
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
            // A person can be renamed without changing the photo bytes or asset version.
            Map<String,File> ready=readyFiles();
            try(Cursor rows=db.rawQuery("SELECT data FROM assets",null)) {
                while(rows.moveToNext()) {
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    JSONObject asset=new JSONObject(rows.getString(0));File local=ready.get(asset.getString("id"));
                    if(local!=null)saveMetadata(local,asset);
                }
            }
            new File(root,"last-sync").createNewFile();new File(root,"last-sync").setLastModified(System.currentTimeMillis());
            Set<String> valid=new HashSet<>();try(Cursor rows=db.rawQuery("SELECT id FROM assets",null)){while(rows.moveToNext())valid.add(rows.getString(0));}
            // Keep an older ready version until its replacement has downloaded successfully.
            synchronized(DISK_LOCK) {File[] old=media.listFiles();if(old!=null)for(File f:old)if(!f.getName().endsWith(".json")&&(f.getName().length()<36||!valid.contains(f.getName().substring(0,36)))){f.delete();new File(f+".json").delete();}}
        }
    }
    private long currentBytes(){long size=0;File[] fs=media.listFiles();if(fs!=null)for(File f:fs)size+=f.length();return size;}
    private static void saveMetadata(File target,JSONObject asset)throws Exception {
        File sidecar=new File(target+".json");byte[] data=asset.toString().getBytes("UTF-8");
        if(sidecar.length()==data.length) {
            byte[] old=new byte[data.length];
            try(DataInputStream in=new DataInputStream(new FileInputStream(sidecar))){in.readFully(old);}
            if(Arrays.equals(old,data))return;
        }
        AtomicFile meta=new AtomicFile(sidecar);FileOutputStream out=meta.startWrite();
        try{out.write(data);meta.finishWrite(out);}catch(Exception e){meta.failWrite(out);throw e;}
    }
    private void ensure(JSONObject asset,boolean evict) throws Exception {
        synchronized(DISK_LOCK) {
            File target=file(asset);if(target.isFile()&&target.length()>0&&new File(target+".json").isFile())return;
            long metadataBytes=asset.toString().getBytes("UTF-8").length;
            long quota=ImmichConfig.CACHE_MB*1048576L,fileLimit=video(asset)?150L<<20:32L<<20;
            long max=Math.min(quota-metadataBytes,Math.min(fileLimit,media.getUsableSpace()-(128L<<20)-metadataBytes));
            if(!evict)max=Math.min(max,quota-currentBytes()-metadataBytes);
            if(max<=0)throw new StorageFull();
            File temp=File.createTempFile("download-",".part",media);
            try {
                try{api.download(asset,temp,max);}catch(ImmichApi.Unplayable e){if(max<fileLimit)throw new StorageFull();throw e;}
                try{if(!MediaSupport.probe(context,temp.getAbsolutePath(),video(asset)))throw new ImmichApi.Unplayable("Media cannot be decoded on this device");}
                catch(OutOfMemoryError e){throw new IOException("Media preflight needs more free memory");}
                if(!evict&&currentBytes()+asset.toString().getBytes("UTF-8").length>quota)throw new StorageFull();
                if(!temp.renameTo(target))throw new IOException("Cannot save Immich cache");
                saveMetadata(target,asset);
                File[] versions=media.listFiles();if(versions!=null)for(File old:versions)
                    if(!old.equals(target)&&!old.getName().endsWith(".json")&&old.getName().startsWith(asset.getString("id")+"-")){old.delete();new File(old+".json").delete();}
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
            return PhotoInformation.remote(c,new JSONObject(data.toString()),new File(path).length());
        }catch(Exception e){return null;}
    }
}
