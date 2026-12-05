package nuts.deez.photoframeslideshow;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import static org.junit.Assert.*;

/** All network traffic in these tests goes to an authenticated loopback fixture. */
@RunWith(AndroidJUnit4.class)
public class ImmichOfflineTest {
    private static final String FIRST="00000000-0000-4000-8000-000000000001";
    private static final String SECOND="00000000-0000-4000-8000-000000000002";
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    private JSONObject asset(String id,String updated,String date)throws Exception {
        return new JSONObject().put("id",id).put("updatedAt",updated).put("type","IMAGE")
            .put("localDateTime",date).put("width",20).put("height",20)
            .put("people",new JSONArray().put(new JSONObject().put("name","Fixture person")));
    }
    private String anniversary() {
        Calendar day=Calendar.getInstance();day.add(Calendar.YEAR,-3);
        return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(day.getTime())+"T12:00:00";
    }
    private static void remove(File file){File[] children=file.listFiles();if(children!=null)for(File child:children)remove(child);file.delete();}

    private final class Fixture implements AutoCloseable {
        final ServerSocket server=new ServerSocket(0,10,InetAddress.getByName("127.0.0.1"));
        final ImmichConfig config=ImmichConfig.load(context);
        final List<String> requests=Collections.synchronizedList(new ArrayList<>());
        final List<String> downloads=Collections.synchronizedList(new ArrayList<>());
        final byte[] preview;
        final File root;
        final Thread worker;
        volatile JSONArray assets=new JSONArray();
        volatile boolean running=true,failSecondPage,invalidImage;
        volatile int searchStatus=200,mediaStatus=200;
        volatile int searchDelayMs;
        volatile String unavailableId="";
        volatile Throwable failure;
        final boolean oldDownloadAll=ImmichConfig.prefs(context).getBoolean("downloadAll",false);
        Fixture()throws Exception {this(false);}
        Fixture(boolean videos)throws Exception {
            config.server="http://127.0.0.1:"+server.getLocalPort();config.key="fixture-"+UUID.randomUUID();
            config.albums="";config.excluded="";config.people="";config.tags="";config.since="";config.until="";
            config.favorites=false;config.memories=false;config.memoryMode="off";config.memoryDays=0;config.memoryInterval=2;
            config.offlineOnly=false;config.videos=videos;config.rating=0;config.syncMinutes=1440;
            ImmichConfig.prefs(context).edit().putBoolean("downloadAll",false).commit();
            root=new File(context.getFilesDir(),"immich/"+config.scope());
            Bitmap image=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888);
            image.eraseColor(0xff32695b);ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            image.compress(Bitmap.CompressFormat.JPEG,90,bytes);image.recycle();preview=bytes.toByteArray();
            worker=new Thread(()->{
                while(running)try(Socket client=server.accept()) {
                    client.setSoTimeout(3000);
                    BufferedReader reader=new BufferedReader(new InputStreamReader(client.getInputStream(),"UTF-8"));
                    String request=reader.readLine(),line;int length=0;boolean authorized=false;
                    while((line=reader.readLine())!=null&&!line.isEmpty()) {
                        if(line.toLowerCase(Locale.US).startsWith("content-length:"))length=Integer.parseInt(line.substring(15).trim());
                        if(line.toLowerCase(Locale.US).startsWith("x-api-key:"))authorized=line.endsWith(config.key);
                    }
                    char[] body=new char[length];int read=0,n;
                    while(read<length&&(n=reader.read(body,read,length-read))>0)read+=n;
                    if(!authorized)throw new AssertionError("Missing API key");
                    requests.add(request);int status=200;byte[] response;
                    if(request.contains("/search/metadata")) {
                        if(!new JSONObject(new String(body)).optBoolean("withPeople"))throw new AssertionError("People metadata must be requested");
                        if(searchDelayMs>0){int delay=searchDelayMs;searchDelayMs=0;Thread.sleep(delay);}
                        status=searchStatus;
                        if(failSecondPage&&new String(body).contains("page-two"))status=503;
                        response=new JSONObject().put("assets",new JSONObject().put("items",assets).put("nextCursor",failSecondPage?"page-two":JSONObject.NULL)).toString().getBytes("UTF-8");
                    } else if(request.contains("/server/ping"))response="{\"res\":\"pong\"}".getBytes("UTF-8");
                    else {
                        downloads.add(request);status=!unavailableId.isEmpty()&&request.contains(unavailableId)?404:mediaStatus;
                        response=invalidImage?"invalid-image".getBytes("UTF-8"):preview;
                    }
                    OutputStream out=client.getOutputStream();
                    out.write(("HTTP/1.1 "+status+" Fixture\r\nContent-Length: "+response.length+"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));out.write(response);out.flush();
                }catch(SocketException ignored){}catch(Throwable e){if(running)failure=e;}
            },"Immich-offline-fixture");worker.setDaemon(true);worker.start();
        }
        ImmichLibrary library()throws Exception{return new ImmichLibrary(context,config);}
        void refresh(){new File(root,"last-sync").setLastModified(1);}
        @Override public void close()throws Exception {
            running=false;server.close();worker.join(4000);remove(root);
            SharedPreferences p=ImmichConfig.prefs(context);SharedPreferences.Editor edit=p.edit();
            for(String key:p.getAll().keySet())if(key.contains(root.getName()))edit.remove(key);
            edit.putBoolean("downloadAll",oldDownloadAll).commit();assertNull(failure);
        }
    }

    @Test public void offlineOnlyReusesCacheWithoutAnyRequestAndRetainsMemoryLabels()throws Exception {
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));
            List<String> online=f.library().scan((files,status)->{});assertEquals(1,online.size());
            String scope=f.config.scope();int requests=f.requests.size();
            f.config.memoryMode="only";f.config.offlineOnly=true;
            assertEquals(scope,f.config.scope());
            ImmichLibrary offline=f.library();String[] status={""};
            assertEquals(online,offline.scan((files,message)->status[0]=message));
            assertEquals(requests,f.requests.size());assertEquals(1,offline.memoryLabels().size());
            assertTrue(offline.memoryLabels().get(online.get(0)).contains("3"));
            assertTrue(ImmichLibrary.caption(context,online.get(0)).contains("Fixture person"));
            assertFalse(status[0].isEmpty());
        }
    }
    @Test public void serverFailureKeepsCacheAndRecoveryRefreshesBeforeNormalInterval()throws Exception {
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));
            List<String> first=f.library().scan((files,status)->{});
            f.searchStatus=503;f.refresh();
            assertEquals(first,f.library().scan((files,status)->{}));
            // A recent sync timestamp must not suppress recovery after a failed scan.
            new File(f.root,"last-sync").setLastModified(System.currentTimeMillis());
            f.searchStatus=200;f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary())).put(asset(SECOND,"v1","2020-01-02T12:00:00"));
            assertEquals(2,f.library().scan((files,status)->{}).size());
        }
    }
    @Test public void incompleteCatalogDoesNotReplaceReadyCatalog()throws Exception {
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));
            List<String> original=f.library().scan((files,status)->{});
            f.assets=new JSONArray().put(asset(SECOND,"v1",anniversary()));f.failSecondPage=true;f.refresh();
            assertEquals(original,f.library().scan((files,status)->{}));
            assertEquals(original,f.library().cached());
        }
    }
    @Test public void updatedAssetKeepsOldVersionUntilNewDownloadSucceeds()throws Exception {
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));
            List<String> original=f.library().scan((files,status)->{});
            f.assets=new JSONArray().put(asset(FIRST,"v2",anniversary()));f.mediaStatus=503;f.refresh();
            assertEquals(original,f.library().scan((files,status)->{}));assertTrue(new File(original.get(0)).isFile());
            f.mediaStatus=200;List<String> replacement=f.library().scan((files,status)->{});
            assertEquals(1,replacement.size());assertNotEquals(original,replacement);assertFalse(new File(original.get(0)).exists());
        }
    }
    @Test public void missingAssetDoesNotBlockOtherDownloadsAndMemoriesDownloadFirst()throws Exception {
        try(Fixture f=new Fixture()) {
            f.config.memoryMode="mixed";
            f.assets=new JSONArray().put(asset(FIRST,"v1","2020-01-02T12:00:00")).put(asset(SECOND,"v1",anniversary()));
            f.unavailableId=SECOND;
            List<String> ready=f.library().scan((files,status)->{});
            assertEquals(1,ready.size());assertTrue(ready.get(0).contains(FIRST));
            assertTrue(f.downloads.get(0).contains(SECOND));assertTrue(f.downloads.get(1).contains(FIRST));
            int attempts=f.downloads.size();f.library().scan((files,status)->{});
            assertEquals(attempts,f.downloads.size());
        }
    }
    @Test public void invalidImageNeverBecomesPlayable()throws Exception {
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));f.invalidImage=true;
            assertTrue(f.library().scan((files,status)->{}).isEmpty());
            File[] files=new File(f.root,"media").listFiles();assertNotNull(files);assertEquals(0,files.length);
        }
    }
    @Test public void invalidVideoIsRejectedBeforeEnteringOfflinePlaylist()throws Exception {
        try(Fixture f=new Fixture(true)) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()).put("type","VIDEO"));
            assertTrue(f.library().scan((files,status)->{}).isEmpty());
            assertEquals(1,f.downloads.size());assertTrue(f.downloads.get(0).contains("/video/playback"));
            File[] files=new File(f.root,"media").listFiles();assertNotNull(files);assertEquals(0,files.length);
        }
    }
    @Test public void peopleNamesAreDistinctAndRefreshWithoutDownloadingPhotoAgain()throws Exception {
        try(Fixture f=new Fixture()) {
            JSONObject photo=asset(FIRST,"v1",anniversary()).put("people",new JSONArray()
                .put(new JSONObject().put("name"," Alice ")).put(new JSONObject().put("name","Bob"))
                .put(new JSONObject().put("name","Alice")).put(new JSONObject().put("name",JSONObject.NULL))
                .put(new JSONObject().put("name","  ")));
            f.assets=new JSONArray().put(photo);List<String> files=f.library().scan((ready,status)->{});
            String caption=ImmichLibrary.caption(context,files.get(0));assertTrue(caption,caption.contains("Alice, Bob"));
            assertEquals(caption.indexOf("Alice"),caption.lastIndexOf("Alice"));assertFalse(caption.contains("null"));
            int downloads=f.downloads.size();
            photo.put("people",new JSONArray().put(new JSONObject().put("name","Renamed person")));f.refresh();
            assertEquals(files,f.library().scan((ready,status)->{}));assertEquals(downloads,f.downloads.size());
            f.config.offlineOnly=true;ImmichLibrary offline=f.library();offline.scan((ready,status)->{});
            assertTrue(ImmichLibrary.caption(context,files.get(0)).contains("Renamed person"));
            assertFalse(ImmichLibrary.caption(context,files.get(0)).contains("Alice"));
            assertTrue(offline.cacheSummary().contains(ImmichConfig.prefs(context).getString("status-"+f.root.getName(),"missing")));
        }
    }
    @Test public void previousCustomQuotaIsIgnoredAndRemovedOnSave()throws Exception {
        SharedPreferences prefs=ImmichConfig.prefs(context),frame=FramePreferences.get(context);
        Map<String,?> oldPrefs=new HashMap<>(prefs.getAll()),oldFrame=new HashMap<>(frame.getAll());
        try(Fixture f=new Fixture()) {
            prefs.edit().putInt("diskMb",32768).putBoolean("showStatus",true).commit();
            assertTrue(f.library().cacheSummary().contains("4096"));
            f.config.save(context);assertFalse(prefs.contains("diskMb"));assertFalse(prefs.contains("showStatus"));
        }finally{restore(prefs,oldPrefs);restore(frame,oldFrame);}
    }
    @Test public void socketTimeoutReturnsCacheInsteadOfLeavingScanUnfinished()throws Exception {
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));
            List<String> original=f.library().scan((files,status)->{});f.refresh();f.searchDelayMs=21000;
            String[] finalStatus={""};
            assertEquals(original,f.library().scan((files,status)->finalStatus[0]=status));
            assertTrue(finalStatus[0],finalStatus[0].toLowerCase(Locale.US).contains("offline"));
            assertTrue(ImmichConfig.prefs(context).getBoolean("retry-"+f.root.getName(),false));
        }
    }
    private void restore(SharedPreferences prefs,Map<String,?> values) {
        SharedPreferences.Editor edit=prefs.edit().clear();
        for(Map.Entry<String,?> item:values.entrySet()) {
            Object value=item.getValue();String key=item.getKey();
            if(value instanceof String)edit.putString(key,(String)value);
            else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
            else if(value instanceof Integer)edit.putInt(key,(Integer)value);
            else if(value instanceof Long)edit.putLong(key,(Long)value);
            else if(value instanceof Float)edit.putFloat(key,(Float)value);
            else if(value instanceof Set){Set<String> copy=new HashSet<>();for(Object entry:(Set<?>)value)copy.add((String)entry);edit.putStringSet(key,copy);}
        }
        edit.commit();
    }
    @Test public void frameShowsVietnamesePeopleAndMemoryWithoutDownloadStatus()throws Exception {
        Instrumentation ins=InstrumentationRegistry.getInstrumentation();
        SharedPreferences frame=FramePreferences.get(context),remote=ImmichConfig.prefs(context);
        Map<String,?> oldFrame=new HashMap<>(frame.getAll()),oldRemote=new HashMap<>(remote.getAll());
        MainActivity[] activity={null};
        try(Fixture f=new Fixture()) {
            f.assets=new JSONArray().put(asset(FIRST,"v1",anniversary()));
            f.library().scan((files,status)->{});
            f.config.memoryMode="only";f.config.offlineOnly=true;f.config.save(context);
            frame.edit().putString("language","vi").putString("mediaSource","immich").putBoolean("autoDark",false)
                .putBoolean("includeVideos",false).putBoolean("showInfo",true).putBoolean("showClock",false).putInt("photoCount",1).putInt("imageTime",3600).commit();
            int requests=f.requests.size();
            activity[0]=(MainActivity)ins.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            MainActivity a=activity[0];
            long deadline=SystemClock.elapsedRealtime()+10000;
            boolean[] visible={false};
            while(!visible[0]&&SystemClock.elapsedRealtime()<deadline) {
                ins.runOnMainSync(()->visible[0]=a.findViewById(R.id.memoryBadge).getVisibility()==View.VISIBLE
                    &&((TextView)a.findViewById(R.id.photoInfo)).getText().toString().contains("Fixture person"));
                SystemClock.sleep(100);
            }
            ins.runOnMainSync(()->{
                TextView badge=a.findViewById(R.id.memoryBadge);
                assertEquals(View.VISIBLE,badge.getVisibility());assertTrue(badge.getText().toString().contains("3 năm trước"));
                TextView info=a.findViewById(R.id.photoInfo);
                assertEquals(View.VISIBLE,info.getVisibility());assertTrue(info.getText().toString().contains("Trong ảnh: Fixture person"));
                assertFalse(info.getText().toString().contains("Immich"));assertFalse(info.getText().toString().contains("offline"));
                a.pause=true;a.controls.refreshPlayback();
                // The independent refresh can run while a photo is paused for an hour.
                try {
                    java.lang.reflect.Field refresh=MainActivity.class.getDeclaredField("mediaRefresh");refresh.setAccessible(true);
                    ((Runnable)refresh.get(a)).run();
                }catch(Exception e){throw new AssertionError(e);}
                assertTrue(a.pause);
                assertEquals(View.VISIBLE,badge.getVisibility());
                Bitmap screenshot=Bitmap.createBitmap(a.image.getRootView().getWidth(),a.image.getRootView().getHeight(),Bitmap.Config.ARGB_8888);
                a.image.getRootView().draw(new android.graphics.Canvas(screenshot));
                try(FileOutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"immich-offline-preview.png"))) {
                    screenshot.compress(Bitmap.CompressFormat.PNG,100,out);
                }catch(IOException e){throw new AssertionError(e);}finally{screenshot.recycle();}
            });
            assertEquals(requests,f.requests.size());
            File broken=new File(f.root,"late-broken.jpg");
            try(FileOutputStream out=new FileOutputStream(broken)){out.write("broken after scan".getBytes("UTF-8"));}
            ins.runOnMainSync(()->{
                remote.edit().putString("memoryMode","off").commit();a.applySettings();
                String good=a.allPictures.get(0);a.allPictures=new ArrayList<>(Arrays.asList(broken.getPath(),good));
                a.refillRemainingPictures();a.imageIndex=a.picturesRemaining.indexOf(broken.getPath());
                a.showPictureAsync(broken.getPath());
            });
            boolean[] skipped={false};deadline=SystemClock.elapsedRealtime()+10000;
            while(!skipped[0]&&SystemClock.elapsedRealtime()<deadline){
                ins.runOnMainSync(()->skipped[0]=!a.picturesRemaining.contains(broken.getPath()));SystemClock.sleep(100);
            }
            assertTrue("late playback failure skipped",skipped[0]);
            ins.runOnMainSync(()->{
                assertTrue(a.image.hasPhoto());assertTrue(a.pause);
                String text=((TextView)a.findViewById(R.id.photoInfo)).getText().toString();
                assertTrue(text.contains("Fixture person"));assertFalse(text.toLowerCase(Locale.US).contains("unsupported"));
                assertEquals(1,a.picturesRemaining.size());
            });
            ins.runOnMainSync(a::finish);activity[0]=null;ins.waitForIdleSync();
        } finally {
            if(activity[0]!=null)ins.runOnMainSync(activity[0]::finish);
            ins.waitForIdleSync();restore(remote,oldRemote);restore(frame,oldFrame);
        }
    }
}
