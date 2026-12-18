package industries.angelic.anextratouch.handlers.client.effects;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import industries.angelic.anextratouch.Config;

public class ShaderRainRipplesTest {

    @Test
    public void eitherSourceCanUseShaderRipplesOnItsOwn() {
        boolean shader = Config.shaderRainRipples;
        boolean rain = Config.rainRipplesEnabled;
        boolean drips = Config.waterDripRipplesEnabled;
        try {
            Config.shaderRainRipples = true;
            Config.rainRipplesEnabled = false;
            Config.waterDripRipplesEnabled = true;
            assertTrue(ShaderRainRipples.enabled());

            Config.waterDripRipplesEnabled = false;
            assertFalse(ShaderRainRipples.enabled());
            Config.rainRipplesEnabled = true;
            assertTrue(ShaderRainRipples.enabled());

            Config.waterDripRipplesEnabled = true;
            assertTrue(ShaderRainRipples.enabled());
            Config.shaderRainRipples = false;
            assertFalse(ShaderRainRipples.enabled());
        } finally {
            Config.shaderRainRipples = shader;
            Config.rainRipplesEnabled = rain;
            Config.waterDripRipplesEnabled = drips;
        }
    }
}
