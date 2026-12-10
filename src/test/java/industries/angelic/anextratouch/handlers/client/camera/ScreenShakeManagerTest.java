package industries.angelic.anextratouch.handlers.client.camera;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Field;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class ScreenShakeManagerTest {

    private Field mask;
    private long previousMask;

    @Before
    public void clear() throws Exception {
        mask = ScreenShakeManager.class.getDeclaredField("instanceMask");
        mask.setAccessible(true);
        previousMask = mask.getLong(null);
        mask.setLong(null, 0);
    }

    @After
    public void restore() throws Exception {
        mask.setLong(null, previousMask);
    }

    @Test
    public void scalesOnlyShakesStartedSinceTheCount() {
        ScreenShakeManager.Slot before = ScreenShakeManager.createDirect();
        before.trauma = 0.8f;
        long count = ScreenShakeManager.started();
        ScreenShakeManager.Slot after = ScreenShakeManager.createDirect();
        after.trauma = 0.8f;

        ScreenShakeManager.scaleStartedSince(count, 0.25f);

        assertEquals(0.8f, before.trauma, 1e-6f);
        assertEquals(0.2f, after.trauma, 1e-6f);
    }

    @Test
    public void restartedShakesCountAsStarted() {
        long handle = ScreenShakeManager.create();
        long count = ScreenShakeManager.started();
        ScreenShakeManager.Slot shake = ScreenShakeManager.get(ScreenShakeManager.recreate(handle));
        shake.trauma = 0.5f;

        ScreenShakeManager.scaleStartedSince(count, 0.5f);

        assertEquals(0.25f, shake.trauma, 1e-6f);
    }

    @Test
    public void loudSoundsScaleFromFullTrauma() {
        // Sound shakes multiply trauma by volume, so a loud one can ask for more than the full shake it gets
        long count = ScreenShakeManager.started();
        ScreenShakeManager.Slot loud = ScreenShakeManager.createDirect();
        loud.trauma = 3.5f;

        ScreenShakeManager.scaleStartedSince(count, 0.1f);

        assertEquals(0.1f, loud.trauma, 1e-6f);
    }
}
