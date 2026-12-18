package industries.angelic.anextratouch.handlers.client.effects.water;

import static org.junit.Assert.*;

import org.junit.Test;

public class WakeShaderAdapterTest {

    private static final String COMPLEMENTARY = "#version 330 compatibility\n"
        + "void main() { vec3 worldGeoNormal; float fresnelM; "
        + "DoLighting(color, shadowMult, playerPos, viewPos, lViewPos, geoNormal, normalM, dither); }";
    private static final String BSL = "#version 120\nvec3 GetWaterNormal() { return vec3(0); }\n"
        + "void main() { float water = 1.0; float fresnel = pow(clamp(1.0 + dot(newNormal, normalize(viewPos)), 0.0, 1.0), 5.0); }";

    @Test
    public void patchesBeforeLightingAndReflectionsWithoutChangingVersion() {
        for (String source : new String[] { COMPLEMENTARY, BSL }) {
            String result = WakeShaderAdapter.patch("gbuffers_water", source, true, false);
            assertTrue(result.startsWith(source.substring(0, source.indexOf('\n'))));
            assertTrue(result.contains("uniform sampler2D aetWakeField;"));
            assertFalse(result.contains("color.rgb"));
            assertFalse(result.contains("color.a"));
            assertTrue(result.indexOf("uniform sampler2D") < result.indexOf("void main"));
            assertTrue(result.lastIndexOf("aetWakeNormal(") > result.indexOf("void main"));
            assertTrue(
                result.lastIndexOf("aetWakeNormal(")
                    < result.lastIndexOf(source == BSL ? "float fresnel" : "DoLighting("));
            assertEquals(result, WakeShaderAdapter.patch("gbuffers_water", result, true, false));
        }
    }

    @Test
    public void rainWorksAloneAndAfterWakesInBothPacks() {
        for (String source : new String[] { COMPLEMENTARY, BSL }) {
            assertEquals(source, WakeShaderAdapter.patch("gbuffers_water", source, false, false));
            String rain = WakeShaderAdapter.patch("gbuffers_water", source, false, true);
            assertFalse(rain.contains("aetWakeField"));
            assertFalse(rain.contains("color ="));
            assertFalse(rain.contains("color.a ="));
            assertTrue(rain.contains("aetGlint = aetRainGlint("));
            assertTrue(rain.contains("uniform sampler2D aetRainField;"));
            assertTrue(rain.lastIndexOf("aetRainNormal(") > rain.indexOf("void main"));
            assertEquals(rain, WakeShaderAdapter.patch("gbuffers_water", rain, false, true));
            String both = WakeShaderAdapter.patch("gbuffers_water", source, true, true);
            assertTrue(both.lastIndexOf("aetWakeNormal(") > both.indexOf("void main"));
            assertTrue(both.lastIndexOf("aetRainNormal(") > both.lastIndexOf("aetWakeNormal("));
            assertTrue(
                both.lastIndexOf("aetRainNormal(") < both.lastIndexOf(source == BSL ? "float fresnel" : "DoLighting("));
        }
    }

    @Test
    public void bslBendsRefractionOnceAndKeepsRainAfterIt() {
        String refraction = "refraction = vec3((newNormal.xy - normal.xy) * 0.5 + 0.5, water); ";
        String source = BSL.replace("float fresnel", refraction + "float fresnel");
        String patched = WakeShaderAdapter.patch("gbuffers_water", source, true, true);
        int bend = patched.indexOf(refraction);
        assertTrue(patched.lastIndexOf("aetWakeNormal(") < bend);
        assertTrue(bend < patched.lastIndexOf("aetRainNormal("));
        assertTrue(patched.indexOf("fresnel = mix(fresnel, 1.0, aetCrest)") > patched.indexOf("float fresnel"));
        assertEquals(bend, patched.lastIndexOf(refraction));
        String ambiguous = source.replace(refraction, refraction + refraction);
        assertEquals(ambiguous, WakeShaderAdapter.patch("gbuffers_water", ambiguous, true, true));
    }

    @Test
    public void leavesUnknownAmbiguousAndNonWaterProgramsIntact() {
        String unknown = "#version 120\nvoid main() { gl_FragColor = vec4(1); }";
        assertEquals(unknown, WakeShaderAdapter.patch("gbuffers_water", unknown, true, false));
        assertEquals(COMPLEMENTARY, WakeShaderAdapter.patch("gbuffers_terrain", COMPLEMENTARY, true, false));
        String ambiguous = COMPLEMENTARY + "\n" + COMPLEMENTARY;
        assertEquals(ambiguous, WakeShaderAdapter.patch("gbuffers_water", ambiguous, true, false));
        assertNull(WakeShaderAdapter.patch("gbuffers_water", null, true, false));
    }
}
