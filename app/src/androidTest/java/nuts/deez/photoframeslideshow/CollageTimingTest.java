package nuts.deez.photoframeslideshow;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CollageTimingTest {
    private final Instrumentation ins=InstrumentationRegistry.getInstrumentation();
    private final Context context=ins.getTargetContext();
    private interface Check {boolean get()throws Exception;}
    private Object field(Object target,String name)throws Exception {Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    private void until(Check check)throws Exception {
        long limit=SystemClock.elapsedRealtime()+10000;boolean[] ready={false};
        while(!ready[0]&&SystemClock.elapsedRealtime()<limit){ins.runOnMainSync(()->{try{ready[0]=check.get();}catch(Exception e){throw new AssertionError(e);}});if(!ready[0])SystemClock.sleep(50);}
        assertTrue("condition reached",ready[0]);
    }
    private void restore(SharedPreferences prefs,Map<String,?> saved) {
        SharedPreferences.Editor edit=prefs.edit().clear();
        for(Map.Entry<String,?> item:saved.entrySet()){
            Object v=item.getValue();String k=item.getKey();
            if(v instanceof String)edit.putString(k,(String)v);else if(v instanceof Boolean)edit.putBoolean(k,(Boolean)v);else if(v instanceof Integer)edit.putInt(k,(Integer)v);else if(v instanceof Long)edit.putLong(k,(Long)v);else if(v instanceof Float)edit.putFloat(k,(Float)v);
            else if(v instanceof Set){Set<String> copy=new HashSet<>();for(Object s:(Set<?>)v)copy.add((String)s);edit.putStringSet(k,copy);}
        }edit.commit();
    }
    private void publish(MainActivity a,List<String> files,boolean complete)throws Exception {
        Method m=MainActivity.class.getDeclaredMethod("applyMediaSources",List.class,int.class,boolean.class,String.class,Map.class);m.setAccessible(true);
        m.invoke(a,files,(Integer)field(a,"scanSerial"),complete,"download fixture",Collections.emptyMap());
    }
    @Test public void downloadBatchesDoNotReplaceCollageOrRestartItsTimer()throws Exception {
        SharedPreferences prefs=FramePreferences.get(context),remote=ImmichConfig.prefs(context);
        Map<String,?> saved=new HashMap<>(prefs.getAll()),savedRemote=new HashMap<>(remote.getAll());
        File dir=new File(context.getCacheDir(),"collage-timing-"+UUID.randomUUID());assertTrue(dir.mkdirs());
        List<String> initial=new ArrayList<>();MainActivity[] activity={null};
        try {
            for(int i=0;i<17;i++){
                File f=new File(dir,String.format(Locale.US,"%02d.jpg",i));Bitmap b=Bitmap.createBitmap(40,30,Bitmap.Config.ARGB_8888);b.eraseColor(0xff102030+i*2000);
                try(FileOutputStream out=new FileOutputStream(f)){b.compress(Bitmap.CompressFormat.JPEG,90,out);}b.recycle();initial.add(f.getPath());
            }
            remote.edit().putString("server","http://127.0.0.1:1").putBoolean("offlineOnly",true).putString("memoryMode","off").commit();
            prefs.edit().putString("mediaSource","immich").putBoolean("includeVideos",false).putBoolean("autoDark",false).putBoolean("blur",false)
                .putBoolean("shuffle",false).putInt("photoCount",2).putInt("imageTime",5).putString("effect","none").commit();
            activity[0]=(MainActivity)ins.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));MainActivity a=activity[0];
            until(()->!(Boolean)field(a,"scanning"));
            for(int mode:new int[]{2,3,4}) {
                List<String> seed=new ArrayList<>(initial.subList(1,13));Object[] old={null};
                ins.runOnMainSync(()->{
                    prefs.edit().putInt("photoCount",mode).commit();a.applySettings();a.allPictures=new ArrayList<>(seed);a.refillRemainingPictures();a.imageIndex=mode;
                    try{old[0]=field(a.image,"current");}catch(Exception e){throw new AssertionError(e);}a.showPictureAsync(a.picturesRemaining.get(a.imageIndex));
                });
                until(()->a.image.hasPhoto()&&field(a.image,"current")!=old[0]);
                int request=a.photoRequest;List<String> page=new ArrayList<>(a.pagePaths(a.imageIndex));long started=(Long)field(a.controls,"started");
                SystemClock.sleep(1200);
                ins.runOnMainSync(()->{try{publish(a,new ArrayList<>(initial.subList(0,14)),false);publish(a,new ArrayList<>(initial),true);}catch(Exception e){throw new AssertionError(e);}});
                ins.runOnMainSync(()->{
                    assertEquals("download must not redraw a "+mode+"-photo page",request,a.photoRequest);
                    assertEquals(page,a.pagePaths(a.imageIndex));
                    try{assertEquals("download must not restart countdown",started,((Long)field(a.controls,"started")).longValue());}catch(Exception e){throw new AssertionError(e);}
                });
                SystemClock.sleep(1500);
                ins.runOnMainSync(()->assertEquals("page must remain after two seconds",request,a.photoRequest));
                until(()->a.photoRequest>request);
                ins.runOnMainSync(()->{
                    assertTrue("full configured interval",SystemClock.elapsedRealtime()-started>=4900);
                    assertEquals(initial.size(),a.picturesRemaining.size());
                    a.pause=true;a.controls.refreshPlayback();
                });
                // A paused page is also held when the catalog changes.
                List<String> paused=new ArrayList<>(a.pagePaths(a.imageIndex));int pausedRequest=a.photoRequest;
                ins.runOnMainSync(()->{
                    try{publish(a,new ArrayList<>(initial.subList(1,16)),true);}catch(Exception e){throw new AssertionError(e);}
                    assertEquals(paused,a.pagePaths(a.imageIndex));assertEquals(pausedRequest,a.photoRequest);
                    a.goToPreviousImage();assertTrue(a.pause);assertEquals(15,a.picturesRemaining.size());assertTrue(a.photoRequest>pausedRequest);a.pause=false;
                });
            }
            // Deliberately hold decoding longer than the selected interval. The timer must
            // start at the successful render, not at the initial request for a collage.
            CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
            try {
                ins.runOnMainSync(()->{
                    a.pause=true;a.controls.refreshPlayback();
                    try{
                        ThreadPoolExecutor worker=(ThreadPoolExecutor)field(a.photoLoader,"worker");worker.getQueue().clear();
                        worker.execute(()->{entered.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
                    }catch(Exception e){throw new AssertionError(e);}
                });
                assertTrue(entered.await(10,TimeUnit.SECONDS));
                ins.runOnMainSync(()->{a.pause=false;a.imageUpdateTime=3;a.photoLoader.clear();a.showPictureAsync(a.picturesRemaining.get(a.imageIndex));a.delayImageUpdate();});
                int loadingRequest=a.photoRequest;
                SystemClock.sleep(3300);
                ins.runOnMainSync(()->assertEquals("timer must not fire during a slow collage decode",loadingRequest,a.photoRequest));
                release.countDown();until(()->!(Boolean)field(a,"loadingPhoto"));
                long visibleAt=(Long)field(a.controls,"started");
                SystemClock.sleep(1000);ins.runOnMainSync(()->assertEquals(loadingRequest,a.photoRequest));
                until(()->a.photoRequest>loadingRequest);
                assertTrue("visible collage gets the full interval",SystemClock.elapsedRealtime()-visibleAt>=2900);
            }finally{release.countDown();}
            ins.runOnMainSync(a::finish);activity[0]=null;ins.waitForIdleSync();
        }finally{
            if(activity[0]!=null)ins.runOnMainSync(activity[0]::finish);ins.waitForIdleSync();restore(remote,savedRemote);restore(prefs,saved);
            File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();
        }
    }
}
