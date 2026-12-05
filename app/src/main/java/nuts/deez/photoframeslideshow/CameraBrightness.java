package nuts.deez.photoframeslideshow;

import java.nio.ByteBuffer;

/** Sparse luma sampling only; no bitmap, image storage or face processing. */
final class CameraBrightness {
    static float score(ByteBuffer y,int width,int height,int rowStride,int pixelStride) {
        if(width<=0||height<=0||rowStride<=0||pixelStride<=0)return Float.NaN;
        long sum=0;int count=0,base=y.position();
        for(int row=0;row<height;row+=Math.max(1,height/16))for(int col=0;col<width;col+=Math.max(1,width/16)) {
            int index=base+row*rowStride+col*pixelStride;
            if(index<y.limit()){sum+=y.get(index)&255;count++;}
        }
        return count==0?Float.NaN:Math.max(0,Math.min(100,((float)sum/count-16)*100/219));
    }
    static float exposureAdjusted(float score,Long exposureNs,Integer iso) {
        if(exposureNs==null||iso==null||exposureNs<=0||iso<=0)return score;
        double gain=Math.max(1,exposureNs/33333333d*iso/100d);
        return (float)(score/Math.min(32,gain));
    }
}
