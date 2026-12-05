package nuts.deez.photoframeslideshow;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.Spinner;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.net.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ImmichIntegrationTest {
    @Test public void existingSourceSelectorKeepsLocalSourcesAndAddsImmich() throws Exception {
        Instrumentation ins=InstrumentationRegistry.getInstrumentation();Context c=ins.getTargetContext();
        SharedPreferences prefs=FramePreferences.get(c);String old=prefs.getString("mediaSource","all");
        SettingsActivity a=(SettingsActivity)ins.startActivitySync(new Intent(c,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            ins.waitForIdleSync();
            for(int position=0;position<3;position++) {
                final int p=position;
                ins.runOnMainSync(()->{Spinner s=a.getWindow().getDecorView().findViewWithTag("mediaSource");assertEquals(3,s.getCount());s.setSelection(p);});
                ins.waitForIdleSync();assertEquals(new String[]{"all","pictures","immich"}[position],prefs.getString("mediaSource",""));
            }
        }finally{prefs.edit().putString("mediaSource",old).commit();ins.runOnMainSync(a::finish);}
    }
    @Test public void changingSourceClearsOldPlaylistButKeepsPlaybackSettings() throws Exception {
        Instrumentation ins=InstrumentationRegistry.getInstrumentation();Context c=ins.getTargetContext();
        SharedPreferences p=FramePreferences.get(c);String source=p.getString("mediaSource","all");
        int count=p.getInt("photoCount",1);boolean dark=p.getBoolean("autoDark",true);
        boolean offline=ImmichConfig.prefs(c).getBoolean("offlineOnly",false);
        ImmichConfig.prefs(c).edit().putBoolean("offlineOnly",true).commit();
        p.edit().putString("mediaSource","pictures").putBoolean("autoDark",false).putInt("photoCount",4).commit();
        MainActivity a=(MainActivity)ins.startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            ins.waitForIdleSync();
            ins.runOnMainSync(()->{
                a.allPictures=new ArrayList<>(Collections.singletonList("/local-fixture.jpg"));
                a.picturesRemaining=new ArrayList<>(a.allPictures);a.imageIndex=0;
                p.edit().putString("mediaSource","immich").commit();a.applySettings();
                assertTrue(a.allPictures.isEmpty());assertTrue(a.picturesRemaining.isEmpty());assertEquals(-1,a.imageIndex);
                assertEquals(4,a.configuredPhotoCount);assertEquals(4,p.getInt("photoCount",0));
                a.allPictures=new ArrayList<>(Collections.singletonList("/immich-fixture.jpg"));
                a.picturesRemaining=new ArrayList<>(a.allPictures);a.imageIndex=0;
                p.edit().putString("mediaSource","pictures").commit();a.applySettings();
                assertTrue(a.allPictures.isEmpty());assertTrue(a.picturesRemaining.isEmpty());assertEquals(-1,a.imageIndex);
            });
        } finally {ins.runOnMainSync(a::finish);p.edit().putString("mediaSource",source).putInt("photoCount",count).putBoolean("autoDark",dark).commit();ImmichConfig.prefs(c).edit().putBoolean("offlineOnly",offline).commit();}
    }
    @Test public void directSourceCachesMediaAndReopensWhenServerIsOffline() throws Exception {
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        ImmichConfig cfg=ImmichConfig.load(c);
        cfg.key="fixture-key";cfg.albums="";cfg.excluded="";cfg.people="";cfg.tags="";cfg.since="";cfg.until="";
        cfg.favorites=false;cfg.memories=false;cfg.memoryMode="off";cfg.offlineOnly=false;cfg.rating=0;cfg.syncMinutes=5;cfg.videos=false;
        byte[] preview;Bitmap bitmap=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,90,bytes);bitmap.recycle();preview=bytes.toByteArray();
        ServerSocket server=new ServerSocket(0,10,InetAddress.getByName("127.0.0.1"));
        cfg.server="http://127.0.0.1:"+server.getLocalPort();
        final boolean[] running={true};final Throwable[] failure={null};
        Thread serving=new Thread(()->{
            while(running[0])try(Socket client=server.accept()) {
                BufferedReader reader=new BufferedReader(new InputStreamReader(client.getInputStream(),"UTF-8"));
                String request=reader.readLine(),line;int length=0;boolean authorized=false;
                while((line=reader.readLine())!=null&&!line.isEmpty()) {
                    if(line.toLowerCase(Locale.US).startsWith("content-length:"))length=Integer.parseInt(line.substring(15).trim());
                    if(line.toLowerCase(Locale.US).startsWith("x-api-key:"))authorized=line.endsWith("fixture-key");
                }
                for(int i=0;i<length;i++)reader.read();
                if(!authorized)throw new AssertionError("Missing API key");
                byte[] body=request.contains("/search/metadata")?
                    ("{\"assets\":{\"items\":[{\"id\":\"00000000-0000-4000-8000-000000000001\",\"type\":\"IMAGE\",\"updatedAt\":\"2026-11-26T00:00:00Z\",\"width\":20,\"height\":20}],\"nextCursor\":null}}").getBytes("UTF-8"):preview;
                OutputStream out=client.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));out.write(body);out.flush();
            }catch(Exception e){if(running[0])failure[0]=e;}catch(Throwable e){failure[0]=e;break;}
        });serving.start();
        File cache=new File(c.getFilesDir(),"immich/"+cfg.scope());
        try {
            ImmichLibrary online=new ImmichLibrary(c,cfg);
            List<String> first=online.scan((files,status)->{});
            assertNull(failure[0]);assertEquals(1,first.size());assertTrue(new File(first.get(0)).isFile());
            running[0]=false;server.close();serving.join(3000);
            new File(cache,"last-sync").setLastModified(1); // Force a failed refresh; old catalog must survive.
            ImmichLibrary offline=new ImmichLibrary(c,cfg);
            List<String> second=offline.scan((files,status)->{});
            assertEquals(first,second);assertTrue(new File(second.get(0)).length()>0);
            assertEquals(1,offline.cached().size());
        } finally {running[0]=false;server.close();remove(cache);}
    }
    private static void remove(File file){File[] children=file.listFiles();if(children!=null)for(File child:children)remove(child);file.delete();}
}
