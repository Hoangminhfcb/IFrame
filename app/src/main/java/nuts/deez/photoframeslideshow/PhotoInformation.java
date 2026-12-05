package nuts.deez.photoframeslideshow;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.text.TextUtils;
import androidx.exifinterface.media.ExifInterface;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

/** One set of information choices for local photos, Immich previews, collages and videos. */
final class PhotoInformation {
    static final String[] KEYS={"infoDate","infoCamera","infoPeople","infoDimensions","infoSize","infoDescription","infoLocation","infoDuration"};
    static final int[] LABELS={R.string.info_date,R.string.info_camera,R.string.info_people,R.string.info_dimensions,R.string.info_size,R.string.info_description,R.string.info_location,R.string.info_duration};
    static String signature(Context context){SharedPreferences p=FramePreferences.get(context);StringBuilder key=new StringBuilder();for(int i=0;i<KEYS.length;i++)key.append(p.getBoolean(KEYS[i],i<3)?'1':'0');return key.toString();}
    private static String text(JSONObject object,String key){return object==null||object.isNull(key)?"":object.optString(key).trim();}
    private static String camera(String make,String model){make=make==null?"":make.trim();model=model==null?"":model.trim();return model.toLowerCase(Locale.ROOT).startsWith(make.toLowerCase(Locale.ROOT))?model:(make+" "+model).trim();}
    private static String date(String date) {
        if(date==null)return "";
        if(date.matches("^\\d{4}[:-]\\d{2}[:-]\\d{2}.*"))return date.substring(8,10)+"/"+date.substring(5,7)+"/"+date.substring(0,4);
        if(date.matches("^\\d{8}T.*"))return date.substring(6,8)+"/"+date.substring(4,6)+"/"+date.substring(0,4);
        return "";
    }
    static String local(Context context,ExifInterface exif,int width,int height,long bytes) {
        String taken=exif==null?null:exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
        if(taken==null&&exif!=null)taken=exif.getAttribute(ExifInterface.TAG_DATETIME);
        return format(context,taken,exif==null?"":camera(exif.getAttribute(ExifInterface.TAG_MAKE),exif.getAttribute(ExifInterface.TAG_MODEL)),"",width,height,bytes,
            exif==null?null:exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION),"",0);
    }
    static String remote(Context context,JSONObject asset,long bytes) {
        JSONObject exif=asset.optJSONObject("exifInfo");String taken=text(asset,"localDateTime");if(taken.isEmpty())taken=text(asset,"fileCreatedAt");
        Set<String> names=new LinkedHashSet<>();JSONArray people=asset.optJSONArray("people");
        if(people!=null)for(int i=0;i<people.length();i++){String name=text(people.optJSONObject(i),"name");if(!name.isEmpty())names.add(name);}
        List<String> location=new ArrayList<>();for(String key:new String[]{"city","state","country"}){String value=text(exif,key);if(!value.isEmpty()&&!location.contains(value))location.add(value);}
        return format(context,taken,camera(text(exif,"make"),text(exif,"model")),TextUtils.join(", ",names),asset.optInt("width"),asset.optInt("height"),bytes,text(exif,"description"),TextUtils.join(", ",location),asset.optLong("duration",0));
    }
    static String video(Context context,String path,int width,int height,int duration) {
        String remote=ImmichLibrary.caption(context,path);if(remote!=null)return remote;
        String taken="";MediaMetadataRetriever reader=new MediaMetadataRetriever();
        try{reader.setDataSource(context,MediaLibrary.uri(path));taken=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE);}catch(Exception ignored){}finally{try{reader.release();}catch(Exception ignored){}}
        return format(context,taken,"","",width,height,MediaLibrary.size(path),"","",duration);
    }
    private static String format(Context context,String taken,String camera,String people,int width,int height,long bytes,String description,String location,long duration) {
        SharedPreferences p=FramePreferences.get(context);List<String> parts=new ArrayList<>();
        String[] values={date(taken),camera,people,width>0&&height>0?width+" × "+height:"",bytes>0?String.format(Locale.getDefault(),"%.1f MB",bytes/1048576f):"",description,location,duration>0?String.format(Locale.getDefault(),"%d:%02d",duration/60000,duration/1000%60):""};
        for(int i=0;i<values.length;i++)if(p.getBoolean(KEYS[i],i<3)&&values[i]!=null&&!values[i].trim().isEmpty())parts.add(i==2?AppLanguage.wrap(context).getString(R.string.immich_photo_people,values[i]):values[i]);
        return TextUtils.join("\n",parts);
    }
}
