package nuts.deez.photoframeslideshow;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.util.Log;
import java.io.*;

/** Device-specific preflight, cached by file version. Never run probes on the UI thread. */
final class MediaSupport implements AutoCloseable {
    private final Context context;
    private final SQLiteDatabase db;
    MediaSupport(Context context) {
        this.context=context.getApplicationContext();
        db=SQLiteDatabase.openOrCreateDatabase(new File(context.getFilesDir(),"media-support.db"),null);
        db.execSQL("CREATE TABLE IF NOT EXISTS checks (source TEXT PRIMARY KEY,version TEXT NOT NULL,playable INTEGER NOT NULL)");
    }
    private String version(String path) {
        File f=new File(path);
        return "1:"+Build.FINGERPRINT+":"+FramePreferences.get(context).getLong("mediaValidationRevision",0)+":"+
            (path.startsWith("content:")?path:f.lastModified()+":"+f.length());
    }
    boolean playable(String path) {
        if(Thread.currentThread().isInterrupted())return false;
        String version=version(path);
        try(Cursor c=db.rawQuery("SELECT playable FROM checks WHERE source=? AND version=?",new String[]{path,version})) {
            if(c.moveToFirst())return c.getInt(0)==1;
        }
        boolean result;
        try {result=probe(context,path,MediaLibrary.isVideo(path));}
        catch(OutOfMemoryError e){Log.w("IFrameMedia","Preflight postponed under memory pressure");return false;}
        if(!Thread.currentThread().isInterrupted())remember(path,version,result);
        return result;
    }
    private void remember(String path,String version,boolean playable) {
        db.execSQL("INSERT OR REPLACE INTO checks VALUES(?,?,?)",new Object[]{path,version,playable?1:0});
    }
    void reject(String path) {remember(path,version(path),false);}
    void invalidate(String path) {db.delete("checks","source=?",new String[]{path});}
    static boolean probe(Context context,String path,boolean video) {
        try {
            if(!video) {
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(InputStream in=MediaLibrary.open(context,path)){BitmapFactory.decodeStream(in,null,options);}
                if(options.outWidth<=0||options.outHeight<=0)return false;
                options.inJustDecodeBounds=false;options.inSampleSize=1;
                while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>256)options.inSampleSize*=2;
                Bitmap image;try(InputStream in=MediaLibrary.open(context,path)){image=BitmapFactory.decodeStream(in,null,options);}
                if(image==null)return false;image.recycle();return true;
            }
            MediaExtractor extractor=new MediaExtractor();
            try {
                extractor.setDataSource(context,MediaLibrary.uri(path),null);
                boolean hasVideo=false;MediaCodecList codecs=new MediaCodecList(MediaCodecList.REGULAR_CODECS);
                for(int i=0;i<extractor.getTrackCount();i++) {
                    MediaFormat format=extractor.getTrackFormat(i);String mime=format.getString(MediaFormat.KEY_MIME);
                    if(mime!=null&&(mime.startsWith("video/")||mime.startsWith("audio/"))) {
                        if(codecs.findDecoderForFormat(format)==null)return false;
                        if(mime.startsWith("video/"))hasVideo=true;
                    }
                }
                if(!hasVideo)return false;
            }finally{extractor.release();}
            MediaMetadataRetriever retriever=new MediaMetadataRetriever();
            try {
                retriever.setDataSource(context,MediaLibrary.uri(path));
                Bitmap frame=retriever.getFrameAtTime();
                if(frame==null)return false;frame.recycle();return true;
            }finally{retriever.release();}
        }catch(Exception e){Log.i("IFrameMedia","Excluded unreadable media during preflight");return false;}
    }
    @Override public void close(){db.close();}
}
