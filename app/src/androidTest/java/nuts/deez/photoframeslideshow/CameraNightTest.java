package nuts.deez.photoframeslideshow;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.view.View;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
import static org.junit.Assume.*;

@RunWith(AndroidJUnit4.class)
public class CameraNightTest {
    private final Instrumentation ins=InstrumentationRegistry.getInstrumentation();
    private final Context context=ins.getTargetContext();
    private void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
    private Object get(Object o,String key)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);}
    private void restore(SharedPreferences p,String key,Map<String,?> saved){SharedPreferences.Editor e=p.edit();if(saved.containsKey(key))e.putBoolean(key,(Boolean)saved.get(key));else e.remove(key);e.commit();}
    @Test public void frontCameraProducesBrightnessAndCloses()throws Exception {
        assumeTrue(CameraLightSensor.available(context));assumeTrue(CameraLightSensor.permission(context));
        SharedPreferences p=FramePreferences.get(context);Map<String,?> saved=new HashMap<>(p.getAll());
        p.edit().putBoolean("autoDark",false).putBoolean("cameraDark",false).commit();
        MainActivity a=(MainActivity)ins.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        CameraLightSensor[] camera={null};CountDownLatch samples=new CountDownLatch(2);float[] last={Float.NaN};
        try {
            ins.waitForIdleSync();ins.runOnMainSync(()->camera[0]=new CameraLightSensor(context,new CameraLightSensor.Listener(){
                @Override public void brightness(float value){last[0]=value;samples.countDown();}
                @Override public void unavailable(){}
            }));
            assertTrue("front camera supplies luma samples: "+CameraLightSensor.problem,samples.await(25,TimeUnit.SECONDS));
            assertTrue(last[0]>=0&&last[0]<=100);System.out.println("Front camera brightness score: "+last[0]);
            camera[0].close();long end=SystemClock.elapsedRealtime()+5000;while(CameraLightSensor.running&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);assertFalse(CameraLightSensor.running);
        }finally{if(camera[0]!=null)camera[0].close();ins.runOnMainSync(()->{if(FrameKiosk.available(a))FrameKiosk.exit(a);a.finish();});ins.waitForIdleSync();restore(p,"autoDark",saved);restore(p,"cameraDark",saved);restore(p,"blockNotificationShade",saved);}
    }
    @Test public void cameraBrightnessDebounceSleepsAndWakesWithoutLosingPause()throws Exception {
        SharedPreferences p=FramePreferences.get(context);Map<String,?> saved=new HashMap<>(p.getAll());
        p.edit().putBoolean("autoDark",false).putBoolean("cameraDark",false).commit();
        MainActivity a=(MainActivity)ins.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Method consider=FrameControls.class.getDeclaredMethod("considerLight",float.class,float.class,float.class);consider.setAccessible(true);
        try {
            ins.waitForIdleSync();
            ins.runOnMainSync(()->{try{((SensorManager)get(a.controls,"sensors")).unregisterListener(a.controls);set(a.controls,"autoDark",true);set(a.controls,"cameraDark",true);set(a.controls,"lightDelay",1);a.pause=true;consider.invoke(a.controls,0f,8f,16f);}catch(Exception e){throw new AssertionError(e);}});
            SystemClock.sleep(1300);
            ins.runOnMainSync(()->{assertTrue(a.controls.nightMode());assertEquals(View.VISIBLE,a.findViewById(R.id.darkCurtain).getVisibility());assertFalse(a.keepAlive.isHeld());assertTrue(a.pause);});
            ins.runOnMainSync(()->{try{consider.invoke(a.controls,100f,8f,16f);}catch(Exception e){throw new AssertionError(e);}});SystemClock.sleep(200);
            ins.runOnMainSync(()->{try{consider.invoke(a.controls,0f,8f,16f);}catch(Exception e){throw new AssertionError(e);}});SystemClock.sleep(1300);assertTrue(a.controls.nightMode());
            ins.runOnMainSync(()->{try{consider.invoke(a.controls,100f,8f,16f);}catch(Exception e){throw new AssertionError(e);}});SystemClock.sleep(1300);
            ins.runOnMainSync(()->{assertFalse(a.controls.nightMode());assertEquals(View.GONE,a.findViewById(R.id.darkCurtain).getVisibility());assertTrue(a.pause);assertTrue(a.keepAlive.isHeld());});
        }finally{ins.runOnMainSync(()->{if(FrameKiosk.available(a))FrameKiosk.exit(a);a.finish();});ins.waitForIdleSync();restore(p,"autoDark",saved);restore(p,"cameraDark",saved);restore(p,"blockNotificationShade",saved);}
    }
    @Test public void configureRequestedCameraMode()throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("enableCameraDark")));
        assertTrue(CameraLightSensor.permission(context));assertTrue(CameraLightSensor.available(context));
        SharedPreferences p=FramePreferences.get(context);p.edit().putBoolean("cameraDark",true).putBoolean("autoDark",true).putInt("cameraDarkThreshold",8).commit();
        System.out.println("Configured front-camera night detection for this explicitly requested device");
    }
}
