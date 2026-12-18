package industries.angelic.anextratouch;

import static org.junit.Assert.*;

import net.minecraftforge.common.config.ConfigCategory;
import net.minecraftforge.common.config.Property;

import org.junit.Test;

public class ShaderSettingsTest {

    @Test
    public void movesWaterSettingsWithoutChangingTheirValuesOrTypes() {
        ConfigCategory water = new ConfigCategory(Config.Categories.waterSplash);
        String[] names = { "RealisticSplashes", "RainRipples", "WaterWakes", "WaterWakeGpu", "WaterWakeQuality",
            "WaterWakeStrength" };
        for (String name : names) {
            String key = "experimental" + name;
            water.put(key, new Property(key, "true", Property.Type.BOOLEAN));
        }
        water.put(
            "experimentalWaterWakeQuality",
            new Property("experimentalWaterWakeQuality", "6", Property.Type.INTEGER));
        water.put(
            "experimentalWaterWakeStrength",
            new Property("experimentalWaterWakeStrength", "1.5", Property.Type.DOUBLE));

        Config.migrateShaderSettings(water);
        Config.migrateShaderSettings(water);
        assertEquals(names.length, water.size());
        for (String name : names) {
            String key = "shader" + name;
            assertEquals(
                key,
                water.get(key)
                    .getName());
        }
        assertEquals(
            Property.Type.BOOLEAN,
            water.get("shaderRainRipples")
                .getType());
        assertTrue(
            water.get("shaderRainRipples")
                .getBoolean(false));
        assertEquals(
            Property.Type.INTEGER,
            water.get("shaderWaterWakeQuality")
                .getType());
        assertEquals(
            6,
            water.get("shaderWaterWakeQuality")
                .getInt());
        assertEquals(
            Property.Type.DOUBLE,
            water.get("shaderWaterWakeStrength")
                .getType());
        assertEquals(
            1.5,
            water.get("shaderWaterWakeStrength")
                .getDouble(),
            0);
    }

    @Test
    public void explicitShaderSettingWinsOverOldPackDefaults() {
        ConfigCategory water = new ConfigCategory(Config.Categories.waterSplash);
        water.put("experimentalWaterWakes", new Property("experimentalWaterWakes", "true", Property.Type.BOOLEAN));
        water.put("shaderWaterWakes", new Property("shaderWaterWakes", "false", Property.Type.BOOLEAN));
        Config.migrateShaderSettings(water);
        assertFalse(water.containsKey("experimentalWaterWakes"));
        assertFalse(
            water.get("shaderWaterWakes")
                .getBoolean(true));
        assertEquals(1, water.size());
    }
}
