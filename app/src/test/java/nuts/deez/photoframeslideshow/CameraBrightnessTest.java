package nuts.deez.photoframeslideshow;

import org.junit.Test;
import java.nio.ByteBuffer;
import static org.junit.Assert.*;

public class CameraBrightnessTest {
    @Test public void blackAndWhiteLumaMapToScoreRange(){assertEquals(0,CameraBrightness.score(ByteBuffer.wrap(new byte[]{16}),1,1,1,1),0);assertEquals(100,CameraBrightness.score(ByteBuffer.wrap(new byte[]{(byte)235}),1,1,1,1),0);}
    @Test public void rowPaddingAndPixelStrideAreIgnored(){ByteBuffer b=ByteBuffer.wrap(new byte[]{16,99,(byte)235,99,88,88,16,99,(byte)235,99,88,88});assertEquals(50,CameraBrightness.score(b,2,2,6,2),.01);}
    @Test public void respectsBufferPositionAndMissingData(){ByteBuffer b=ByteBuffer.wrap(new byte[]{100,100,16,16});b.position(2);assertEquals(0,CameraBrightness.score(b,2,1,2,1),0);assertTrue(Float.isNaN(CameraBrightness.score(b,0,1,2,1)));}
    @Test public void exposureGainDoesNotMakeDarkRoomsLookArtificiallyBright(){assertEquals(10,CameraBrightness.exposureAdjusted(80,66666666L,400),.01);assertEquals(80,CameraBrightness.exposureAdjusted(80,null,null),0);assertEquals(80,CameraBrightness.exposureAdjusted(80,1000000L,100),0);}
}
