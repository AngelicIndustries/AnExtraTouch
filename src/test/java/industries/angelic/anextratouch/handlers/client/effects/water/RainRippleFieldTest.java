package industries.angelic.anextratouch.handlers.client.effects.water;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RainRippleFieldTest {

    @Test
    public void storesSubCellPositionHeightAndAgeAcrossBlockBoundaries() {
        RainRippleField field = new RainRippleField();
        field.advance(-12, -12);
        field.impact(-0.625, 63, 0.125);
        assertEquals(0xC0403F01, field.pixels()[24 * RainRippleField.SIZE + 22]);
        field.advance(-11, -13);
        assertEquals(0xC0403F02, field.pixels()[26 * RainRippleField.SIZE + 20]);
        assertEquals(0, field.pixels()[24 * RainRippleField.SIZE + 22]);
        field.advance(90, 130);
        assertFalse(field.isActive());
        field.advance(-12, -12);
        assertEquals(0, field.pixels()[24 * RainRippleField.SIZE + 22]);
    }

    @Test
    public void denseRainCannotRestartTheSameRingEveryTick() {
        RainRippleField field = new RainRippleField();
        field.impact(0, 12, 0);
        for (int i = 1; i <= 6; i++) {
            field.impact(0.25, 12, 0.25);
            assertEquals(0x00000C00 + i, field.pixels()[0]);
            field.advance(0, 0);
        }
        field.impact(0.25, 12, 0.25);
        assertEquals(0x80800C01, field.pixels()[0]);
        for (int i = 0; i < 10; i++) {
            assertTrue(field.isActive());
            field.advance(0, 0);
        }
        assertFalse(field.isActive());
        assertEquals(0, field.pixels()[0]);
    }

    @Test
    public void outOfBoundsDropsDoNotWrap() {
        RainRippleField field = new RainRippleField();
        field.impact(-0.01, 6, 0);
        field.impact(1, 6, 24);
        field.impact(0, 256, 0);
        assertFalse(field.isActive());
    }
}
