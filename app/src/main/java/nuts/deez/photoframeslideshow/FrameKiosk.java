package nuts.deez.photoframeslideshow;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;
import java.lang.ref.WeakReference;

/** Android 8+ managed lock task. Never falls back to user screen pinning. */
final class FrameKiosk {
    private static WeakReference<Activity> starter=new WeakReference<>(null);
    static ComponentName admin(Context c){return new ComponentName(c,FrameDeviceAdminReceiver.class);}
    private static DevicePolicyManager policy(Context c){return (DevicePolicyManager)c.getSystemService(Context.DEVICE_POLICY_SERVICE);}
    static boolean available(Context c){DevicePolicyManager p=policy(c);return Build.VERSION.SDK_INT>=26&&p!=null&&p.isDeviceOwnerApp(c.getPackageName());}
    static boolean locked(Context c){return Build.VERSION.SDK_INT>=23&&((ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE)).getLockTaskModeState()==ActivityManager.LOCK_TASK_MODE_LOCKED;}
    static void apply(Activity activity) {
        if(!available(activity))return;
        DevicePolicyManager p=policy(activity);
        try {
            if(!FramePreferences.get(activity).getBoolean("blockNotificationShade",true)){stop(activity);return;}
            KeyguardManager keyguard=(KeyguardManager)activity.getSystemService(Context.KEYGUARD_SERVICE);
            if(keyguard!=null&&keyguard.isDeviceLocked())return;
            p.setLockTaskPackages(admin(activity),new String[]{activity.getPackageName()});
            // Keep power/restart available, while Home, Recents and notification gestures stay off.
            if(Build.VERSION.SDK_INT>=28)p.setLockTaskFeatures(admin(activity),DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS);
            if(!locked(activity)&&p.isLockTaskPermitted(activity.getPackageName())){activity.startLockTask();starter=new WeakReference<>(activity);}
        }catch(RuntimeException e){
            Log.e("IFrameKiosk","Cannot start managed kiosk",e);
            FramePreferences.get(activity).edit().putBoolean("blockNotificationShade",false).apply();
            try{stop(activity);}catch(RuntimeException ignored){}
            Toast.makeText(activity,R.string.kiosk_failed,Toast.LENGTH_LONG).show();
        }
    }
    private static void stop(Context c) {
        if(!available(c))return;
        if(locked(c)) {
            Activity owner=starter.get();
            if(owner==null||owner.isDestroyed())owner=c instanceof Activity?(Activity)c:null;
            // Stop from the starting activity first. Revoking the allowlist while still
            // locked can finish the entire task, including the user's Settings screen.
            if(owner!=null)try{owner.stopLockTask();}catch(RuntimeException e){Log.w("IFrameKiosk","Using policy fallback to exit kiosk",e);}
        }
        policy(c).setLockTaskPackages(admin(c),new String[0]);starter.clear();
    }
    static void exit(Activity activity) {
        FramePreferences.get(activity).edit().putBoolean("blockNotificationShade",false).apply();
        try{stop(activity);}catch(RuntimeException e){Log.e("IFrameKiosk","Cannot exit managed kiosk",e);Toast.makeText(activity,R.string.kiosk_failed,Toast.LENGTH_LONG).show();}
    }
    @SuppressWarnings("deprecation") static void releaseManagement(Activity activity) {
        exit(activity);
        if(!available(activity))return;
        try{
            DevicePolicyManager p=policy(activity);p.clearDeviceOwnerApp(activity.getPackageName());
            if(p.isAdminActive(admin(activity)))p.removeActiveAdmin(admin(activity));
            activity.recreate();
        }catch(RuntimeException e){Log.e("IFrameKiosk","Cannot release device owner",e);Toast.makeText(activity,R.string.kiosk_failed,Toast.LENGTH_LONG).show();}
    }
}
