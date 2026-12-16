package industries.angelic.anextratouch.handlers.client.effects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SimulatedSplashTest {

    @Test
    public void flipbookCoversTheWholeLifeAndClamps() {
        assertEquals(0.0F, SimulatedSplash.framePosition(-0.5F), 0.0F);
        assertEquals(0.0F, SimulatedSplash.framePosition(0.0F), 0.0F);
        assertEquals((SimulatedSplash.FRAMES - 1) / 2.0F, SimulatedSplash.framePosition(0.5F), 1.0E-4F);
        assertEquals(SimulatedSplash.FRAMES - 1, SimulatedSplash.framePosition(1.0F), 0.0F);
        assertEquals(SimulatedSplash.FRAMES - 1, SimulatedSplash.framePosition(1.5F), 0.0F);
    }

    @Test
    public void widerAndFasterEntriesSplashBigger() {
        assertTrue(SimulatedSplash.scale(0.6F, 0.6F) > SimulatedSplash.scale(0.3F, 0.6F));
        assertTrue(SimulatedSplash.scale(0.6F, 0.8F) > SimulatedSplash.scale(0.6F, 0.2F));
        // Speed past the simulated entry adds nothing; tiny and huge entities stay in range.
        assertEquals(SimulatedSplash.scale(0.6F, 0.8F), SimulatedSplash.scale(0.6F, 2.0F), 1.0E-6F);
        assertEquals(SimulatedSplash.scale(0.01F, 0.8F), SimulatedSplash.scale(0.16F, 0.8F), 1.0E-6F);
        assertTrue(SimulatedSplash.scale(10.0F, 2.0F) <= 3.0F);
    }

    @Test
    public void flipbookFadesAroundACameraInsideIt() {
        SimulatedSplash splash = new SimulatedSplash(null, 0, 0, 0, 0.6F, 0.8F, new float[] { 0.2F, 0.3F, 0.8F });
        assertEquals(0.0F, splash.closeFade(0.0F), 0.0F);
        assertEquals(1.0F, splash.closeFade(splash.size), 0.0F);
        assertTrue(splash.closeFade(splash.size * 0.5F) > 0.0F);
    }
}
