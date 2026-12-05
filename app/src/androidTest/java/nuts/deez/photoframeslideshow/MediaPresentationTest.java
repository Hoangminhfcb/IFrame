package nuts.deez.photoframeslideshow;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.widget.Switch;
import androidx.exifinterface.media.ExifInterface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class MediaPresentationTest {
    private final Instrumentation ins=InstrumentationRegistry.getInstrumentation();
    private final Context context=ins.getTargetContext();
    private Map<String,?> saved;
    @Before public void defaults(){SharedPreferences p=FramePreferences.get(context);saved=new HashMap<>(p.getAll());SharedPreferences.Editor edit=p.edit();for(String key:PhotoInformation.KEYS)edit.remove(key);edit.commit();}
    @After public void restore(){
        SharedPreferences.Editor edit=FramePreferences.get(context).edit().clear();
        for(Map.Entry<String,?> item:saved.entrySet()){
            Object v=item.getValue();String k=item.getKey();
            if(v instanceof String)edit.putString(k,(String)v);else if(v instanceof Boolean)edit.putBoolean(k,(Boolean)v);else if(v instanceof Integer)edit.putInt(k,(Integer)v);else if(v instanceof Long)edit.putLong(k,(Long)v);else if(v instanceof Float)edit.putFloat(k,(Float)v);
            else if(v instanceof Set){Set<String> copy=new HashSet<>();for(Object s:(Set<?>)v)copy.add((String)s);edit.putStringSet(k,copy);}
        }edit.commit();
    }
    private void photo(File file)throws Exception {
        Bitmap image=Bitmap.createBitmap(40,30,Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.JPEG,90,out);}finally{image.recycle();}
    }
    @Test public void defaultsShowOnlyCaptureDateDeviceAndPeople()throws Exception {
        JSONObject asset=new JSONObject().put("localDateTime","2020-03-04T18:20:00").put("width",6000).put("height",4000)
            .put("people",new JSONArray().put(new JSONObject().put("name","Lan")))
            .put("exifInfo",new JSONObject().put("make","Canon").put("model","Canon EOS R").put("description","Private description").put("city","Hanoi"));
        String info=PhotoInformation.remote(context,asset,2097152);
        assertTrue(info.contains("04/03/2020"));assertTrue(info.contains("Canon EOS R"));assertTrue(info.contains("Lan"));
        assertFalse(info.contains("6000"));assertFalse(info.contains("MB"));assertFalse(info.contains("Private description"));assertFalse(info.contains("Hanoi"));
        SharedPreferences.Editor edit=FramePreferences.get(context).edit();for(String key:PhotoInformation.KEYS)edit.putBoolean(key,false);edit.commit();
        assertEquals("",PhotoInformation.remote(context,asset,2097152));
        FramePreferences.get(context).edit().putBoolean("infoDimensions",true).putBoolean("infoSize",true).putBoolean("infoDescription",true).putBoolean("infoLocation",true).commit();
        info=PhotoInformation.remote(context,asset,2097152);
        assertTrue(info.contains("6000 × 4000"));assertTrue(info.contains("MB"));assertTrue(info.contains("Private description"));assertTrue(info.contains("Hanoi"));
        assertFalse(info.contains("Lan"));assertFalse(info.contains("Canon"));assertFalse(info.contains("2020"));
    }
    @Test public void localScanFiltersBadFilesAndRechecksChangedFilesAcrossSessions()throws Exception {
        File dir=new File(context.getCacheDir(),"support-"+UUID.randomUUID());assertTrue(dir.mkdirs());
        File good=new File(dir,"good.jpg"),bad=new File(dir,"broken.jpg"),video=new File(dir,"fake.mp4");
        try {
            photo(good);try(FileOutputStream out=new FileOutputStream(bad)){out.write("unsupported".getBytes("UTF-8"));}
            photo(video); // An image renamed to MP4 is not a playable video.
            List<String> files=MediaLibrary.scan(context,false,true,dir.getAbsolutePath());
            assertEquals(Collections.singletonList(good.getAbsolutePath()),files);
            try(MediaSupport support=new MediaSupport(context)){assertFalse(support.playable(bad.getAbsolutePath()));support.reject(good.getAbsolutePath());}
            try(MediaSupport support=new MediaSupport(context)){assertFalse(support.playable(good.getAbsolutePath()));}
            photo(bad);assertTrue(good.setLastModified(good.lastModified()+2000));
            try(MediaSupport support=new MediaSupport(context)){assertTrue(support.playable(bad.getAbsolutePath()));assertTrue(support.playable(good.getAbsolutePath()));}
        }finally{try(MediaSupport support=new MediaSupport(context)){for(File f:new File[]{good,bad,video}){support.invalidate(f.getAbsolutePath());f.delete();}}dir.delete();}
    }
    @Test public void supportedAvcAacVideoPassesDevicePreflight()throws Exception {
        File video=new File(context.getCacheDir(),"supported-"+UUID.randomUUID()+".mp4");
        try {
            try(InputStream in=ins.getContext().getAssets().open("supported-avc.mp4");FileOutputStream out=new FileOutputStream(video)) {
                byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }
            try(MediaSupport support=new MediaSupport(context)){assertTrue("baseline AVC / AAC should remain playable",support.playable(video.getPath()));}
        }finally{try(MediaSupport support=new MediaSupport(context)){support.invalidate(video.getPath());}video.delete();}
    }
    private PhotoLoader.Photo load(PhotoLoader loader,List<String> files)throws Exception {
        CountDownLatch done=new CountDownLatch(1);AtomicReference<PhotoLoader.Photo> result=new AtomicReference<>();
        ins.runOnMainSync(()->loader.loadPage(files,200,150,false,false,p->{result.set(p);done.countDown();}));
        assertTrue(done.await(10,TimeUnit.SECONDS));return result.get();
    }
    @Test public void infoChoicesRefreshRamCacheAndCollageReportsOnlyBadMembers()throws Exception {
        File good=new File(context.getCacheDir(),"info-"+UUID.randomUUID()+".jpg"),bad=new File(context.getCacheDir(),"missing-"+UUID.randomUUID()+".jpg");
        PhotoLoader loader=new PhotoLoader(context);
        try {
            photo(good);ExifInterface exif=new ExifInterface(good.getPath());exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL,"2021:07:09 12:34:56");exif.setAttribute(ExifInterface.TAG_MODEL,"Fixture camera");exif.saveAttributes();
            String info=load(loader,Collections.singletonList(good.getPath())).info;
            assertTrue(info.contains("09/07/2021"));assertTrue(info.contains("Fixture camera"));assertFalse(info.contains("40 × 30"));
            FramePreferences.get(context).edit().putBoolean("infoDate",false).putBoolean("infoDimensions",true).commit();
            info=load(loader,Collections.singletonList(good.getPath())).info;
            assertFalse(info.contains("2021"));assertTrue(info.contains("40 × 30"));
            PhotoLoader.Photo failed=load(loader,Arrays.asList(good.getPath(),bad.getPath()));
            assertNull(failed.photo);assertEquals(Collections.singletonList(bad.getPath()),failed.unavailable);
        }finally{ins.runOnMainSync(loader::close);good.delete();bad.delete();}
    }
    @Test public void settingsExposeAndSaveIndividualFields()throws Exception {
        SettingsActivity a=(SettingsActivity)ins.startActivitySync(new Intent(context,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{ins.waitForIdleSync();ins.runOnMainSync(()->{
            for(int i=0;i<PhotoInformation.KEYS.length;i++){Switch control=a.getWindow().getDecorView().findViewWithTag(PhotoInformation.KEYS[i]);assertNotNull(control);assertEquals(i<3,control.isChecked());}
            Switch size=a.getWindow().getDecorView().findViewWithTag("infoSize");size.performClick();assertTrue(FramePreferences.get(context).getBoolean("infoSize",false));
        });}finally{ins.runOnMainSync(a::finish);ins.waitForIdleSync();}
    }
}
