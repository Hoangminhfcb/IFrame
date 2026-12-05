package nuts.deez.photoframeslideshow;

import android.app.ActivityManager;
import android.app.Instrumentation;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.Switch;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static org.junit.Assume.*;

@RunWith(AndroidJUnit4.class)
public class FrameKioskTest {
    private final Instrumentation ins=InstrumentationRegistry.getInstrumentation();
    private final Context context=ins.getTargetContext();
    private void await(boolean locked)throws Exception {
        long until=SystemClock.elapsedRealtime()+5000;
        while(FrameKiosk.locked(context)!=locked&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(100);
        assertEquals(locked,FrameKiosk.locked(context));
    }
    @Test public void unmanagedDeviceDoesNotFallBackToScreenPinning()throws Exception {
        assumeTrue(android.os.Build.VERSION.SDK_INT>=26);assumeFalse(FrameKiosk.available(context));
        SettingsActivity a=(SettingsActivity)ins.startActivitySync(new Intent(context,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{ins.waitForIdleSync();ins.runOnMainSync(()->{
            Switch toggle=a.getWindow().getDecorView().findViewWithTag("blockNotificationShade");assertFalse(toggle.isEnabled());
            FrameKiosk.apply(a);assertEquals(ActivityManager.LOCK_TASK_MODE_NONE,((ActivityManager)a.getSystemService(Context.ACTIVITY_SERVICE)).getLockTaskModeState());
        });}finally{ins.runOnMainSync(a::finish);ins.waitForIdleSync();}
    }
    @Test public void ownerCanEnableAndExitKioskFromSettings()throws Exception {
        assumeTrue(FrameKiosk.available(context));
        SharedPreferences prefs=FramePreferences.get(context);boolean existed=prefs.contains("blockNotificationShade"),old=prefs.getBoolean("blockNotificationShade",true);
        SettingsActivity a=(SettingsActivity)ins.startActivitySync(new Intent(context,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            ins.waitForIdleSync();
            ins.runOnMainSync(()->{FrameKiosk.exit(a);Switch toggle=a.getWindow().getDecorView().findViewWithTag("blockNotificationShade");assertTrue(toggle.isEnabled());toggle.setChecked(false);});await(false);
            ins.runOnMainSync(()->{Switch toggle=a.getWindow().getDecorView().findViewWithTag("blockNotificationShade");toggle.setChecked(true);});await(true);
            DevicePolicyManager policy=(DevicePolicyManager)context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            assertArrayEquals(new String[]{context.getPackageName()},policy.getLockTaskPackages(FrameKiosk.admin(context)));
            if(android.os.Build.VERSION.SDK_INT>=28)assertEquals(DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS,policy.getLockTaskFeatures(FrameKiosk.admin(context)));
            ins.runOnMainSync(()->{Button exit=a.getWindow().getDecorView().findViewWithTag("exitKiosk");assertNotNull(exit);exit.performClick();});await(false);
            assertFalse(prefs.getBoolean("blockNotificationShade",true));
            assertArrayEquals(new String[0],policy.getLockTaskPackages(FrameKiosk.admin(context)));
        }finally{
            ins.runOnMainSync(()->{FrameKiosk.exit(a);if(existed)prefs.edit().putBoolean("blockNotificationShade",old).commit();else prefs.edit().remove("blockNotificationShade").commit();a.finish();});ins.waitForIdleSync();
        }
    }
    @Test public void exitFromSettingsOpenedByLockedFrameKeepsSettingsUsable()throws Exception {
        assumeTrue(FrameKiosk.available(context));
        SharedPreferences prefs=FramePreferences.get(context);boolean existed=prefs.contains("blockNotificationShade"),old=prefs.getBoolean("blockNotificationShade",true);
        MainActivity[] frame={null};SettingsActivity[] settings={null};
        Instrumentation.ActivityMonitor monitor=ins.addMonitor(SettingsActivity.class.getName(),null,false);
        try {
            prefs.edit().putBoolean("blockNotificationShade",true).commit();
            frame[0]=(MainActivity)ins.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));await(true);
            ins.runOnMainSync(()->frame[0].controls.showSettings());
            settings[0]=(SettingsActivity)ins.waitForMonitorWithTimeout(monitor,5000);assertNotNull(settings[0]);ins.waitForIdleSync();
            ins.runOnMainSync(()->((Button)settings[0].getWindow().getDecorView().findViewWithTag("exitKiosk")).performClick());await(false);
            ins.runOnMainSync(()->{
                assertFalse("settings must remain open after exit",settings[0].isFinishing());
                ((Switch)settings[0].getWindow().getDecorView().findViewWithTag("blockNotificationShade")).setChecked(true);
            });await(true);
            ins.runOnMainSync(()->((Button)settings[0].getWindow().getDecorView().findViewWithTag("exitKiosk")).performClick());await(false);
        }finally{
            ins.removeMonitor(monitor);
            ins.runOnMainSync(()->{
                if(settings[0]!=null){FrameKiosk.exit(settings[0]);settings[0].finish();}
                if(frame[0]!=null){FrameKiosk.exit(frame[0]);frame[0].finish();}
                if(existed)prefs.edit().putBoolean("blockNotificationShade",old).commit();else prefs.edit().remove("blockNotificationShade").commit();
            });ins.waitForIdleSync();
        }
    }
}
