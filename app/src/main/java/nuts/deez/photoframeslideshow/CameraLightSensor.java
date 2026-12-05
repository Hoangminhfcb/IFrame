package nuts.deez.photoframeslideshow;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.*;
import android.util.Range;
import android.util.Size;
import androidx.core.content.ContextCompat;
import java.util.Collections;

/** Front camera Y plane, foreground only. No photos, video, audio or network output. */
final class CameraLightSensor implements AutoCloseable {
    interface Listener {void brightness(float score);void unavailable();}
    private final Context context;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final HandlerThread thread=new HandlerThread("IFrame-light-camera");
    private final Handler worker;
    private CameraDevice device;
    private CameraCaptureSession session;
    private ImageReader reader;
    private volatile boolean closed;
    private boolean opening;
    private long openedAt,lastSample;
    private Long exposure;
    private Integer iso;
    static volatile float latestScore=Float.NaN;
    static volatile long sampledAt;
    static volatile boolean running;
    static volatile String problem="";

    CameraLightSensor(Context context,Listener listener){this.context=context.getApplicationContext();this.listener=listener;thread.start();worker=new Handler(thread.getLooper());worker.post(this::open);}
    static boolean permission(Context c){return ContextCompat.checkSelfPermission(c,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    private static String front(CameraManager manager)throws CameraAccessException {
        for(String id:manager.getCameraIdList())if(Integer.valueOf(CameraCharacteristics.LENS_FACING_FRONT).equals(manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)))return id;
        return null;
    }
    static boolean available(Context c){return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT);}
    private void release(){running=false;if(session!=null){session.close();session=null;}if(device!=null){device.close();device=null;}if(reader!=null){reader.close();reader=null;}}
    private void failed(String reason){
        if(closed)return;problem=reason;release();
        android.util.Log.w("IFrameLight",reason);
        main.post(()->{if(!closed)listener.unavailable();});
        worker.removeCallbacks(retry);worker.postDelayed(retry,15000);
    }
    private final Runnable retry=this::open;
    @SuppressLint("MissingPermission") private void open(){
        if(closed)return;
        try {
            if(!permission(context)){failed("Camera permission missing");return;}
            CameraManager manager=(CameraManager)context.getSystemService(Context.CAMERA_SERVICE);String id=front(manager);
            if(id==null){failed("No front camera");return;}
            CameraCharacteristics info=manager.getCameraCharacteristics(id);
            StreamConfigurationMap map=info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size chosen=null;Size[] sizes=map==null?null:map.getOutputSizes(ImageFormat.YUV_420_888);
            if(sizes!=null)for(Size size:sizes)if(chosen==null||(long)size.getWidth()*size.getHeight()<(long)chosen.getWidth()*chosen.getHeight())chosen=size;
            if(chosen==null){failed("Front camera has no YUV output");return;}
            final Range<Integer>[] rates=info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            reader=ImageReader.newInstance(chosen.getWidth(),chosen.getHeight(),ImageFormat.YUV_420_888,2);
            reader.setOnImageAvailableListener(this::read,worker);
            opening=true;manager.openCamera(id,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice camera){
                    opening=false;if(closed){camera.close();thread.quitSafely();return;}device=camera;
                    try{camera.createCaptureSession(Collections.singletonList(reader.getSurface()),new CameraCaptureSession.StateCallback(){
                        @Override public void onConfigured(CameraCaptureSession active){
                            if(closed||device!=camera){active.close();return;}session=active;
                            try {
                                CaptureRequest.Builder request=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(reader.getSurface());
                                request.set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO);
                                request.set(CaptureRequest.FLASH_MODE,CaptureRequest.FLASH_MODE_OFF);
                                Range<Integer> rate=null;if(rates!=null)for(Range<Integer> r:rates)if(rate==null||r.getUpper()<rate.getUpper()||r.getUpper().equals(rate.getUpper())&&r.getLower()<rate.getLower())rate=r;
                                if(rate!=null)request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,rate);
                                exposure=null;iso=null;openedAt=SystemClock.elapsedRealtime();lastSample=0;problem="";running=true;
                                active.setRepeatingRequest(request.build(),new CameraCaptureSession.CaptureCallback(){
                                    @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest r,TotalCaptureResult result){exposure=result.get(CaptureResult.SENSOR_EXPOSURE_TIME);iso=result.get(CaptureResult.SENSOR_SENSITIVITY);}
                                },worker);
                            }catch(Exception e){failed("Cannot sample front camera");}
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession s){if(device==camera)failed("Cannot configure front camera");}
                    },worker);}catch(Exception e){failed("Cannot open front camera session");}
                }
                @Override public void onDisconnected(CameraDevice camera){opening=false;camera.close();if(closed)thread.quitSafely();else if(device==camera)failed("Front camera disconnected");}
                @Override public void onError(CameraDevice camera,int error){opening=false;camera.close();if(closed)thread.quitSafely();else if(device==null||device==camera)failed("Front camera unavailable ("+error+")");}
            },worker);
        }catch(Exception e){opening=false;failed("Cannot access front camera");}
    }
    private void read(ImageReader source){
        if(closed||source!=reader)return;
        try(Image image=source.acquireLatestImage()) {
            long now=SystemClock.elapsedRealtime();if(closed||image==null||now-openedAt<1500||now-lastSample<2000)return;
            Image.Plane y=image.getPlanes()[0];float score=CameraBrightness.exposureAdjusted(CameraBrightness.score(y.getBuffer(),image.getWidth(),image.getHeight(),y.getRowStride(),y.getPixelStride()),exposure,iso);
            if(Float.isNaN(score)||Float.isInfinite(score))return;
            if(lastSample==0)android.util.Log.i("IFrameLight","Front camera brightness score: "+score+" / 100");
            lastSample=now;latestScore=score;sampledAt=System.currentTimeMillis();problem="";
            main.post(()->{if(!closed)listener.brightness(score);});
        }catch(Exception e){if(!closed)failed("Cannot read camera brightness");}
    }
    @Override public void close(){if(closed)return;closed=true;worker.removeCallbacksAndMessages(null);worker.post(()->{release();if(!opening)thread.quitSafely();});}
}
