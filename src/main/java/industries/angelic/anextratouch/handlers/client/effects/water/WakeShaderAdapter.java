package industries.angelic.anextratouch.handlers.client.effects.water;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.IOUtils;

/** Deliberately narrow adapters: an unknown source is returned intact. Runs after pack preprocessing. */
public final class WakeShaderAdapter {

    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{");
    private static final Pattern COMPLEMENTARY = Pattern.compile(
        "\\bDoLighting\\s*\\(\\s*color\\s*,\\s*shadowMult\\s*,\\s*playerPos\\s*,\\s*viewPos\\s*,\\s*lViewPos\\s*,\\s*geoNormal\\s*,\\s*normalM\\s*,");
    private static final Pattern BSL = Pattern.compile(
        "\\bfloat\\s+fresnel\\s*=\\s*pow\\s*\\(\\s*clamp\\s*\\(\\s*1\\.0\\s*\\+\\s*dot\\s*\\(\\s*newNormal\\s*,");
    private static final String WAKE = loadFunctions("wake");
    private static final String RAIN = loadFunctions("rain");

    private WakeShaderAdapter() {}

    public static String patch(String name, String source, boolean wakes, boolean rain) {
        if ((!wakes && !rain) || source == null || source.contains("aetRainField")) return source;
        if (!"gbuffers_water".equals(name) || source.contains("aetWakeField")) return source;
        Matcher main = MAIN.matcher(source);
        if (!main.find()) return source;
        int mainStart = main.start();
        Matcher anchor = COMPLEMENTARY.matcher(source);
        String insertion;
        int end;
        if (anchor.find() && source.contains("worldGeoNormal") && source.contains("fresnelM")) {
            end = anchor.start();
            // Complementary calculates reflection strength before the material normal.
            insertion = "if (mat == 32000) {\nvec3 aetN = normalM;\n" + (rain ? "float aetGlint;\n" : "")
                + normals(wakes, rain, "aetN", "geoNormal", "playerPos", "nViewPos")
                + (rain
                    ? "fresnelM = mix(fresnelM, 1.0, aetGlint);\n"
                        + "color = mix(color, vec4(0.82, 0.92, 1.0, 1.0), 0.65 * aetGlint);\n"
                    : "")
                + "if (any(notEqual(aetN, normalM))) { normalM = aetN;\n"
                + "fresnel = clamp(1.0 + dot(normalM, nViewPos), 0.0, 1.0);\n"
                + "}\n}\n";
        } else {
            anchor = BSL.matcher(source);
            if (!anchor.find() || !source.contains("GetWaterNormal") || !source.contains("float water")) return source;
            end = anchor.start();
            insertion = (rain ? "float aetGlint = 0.0;\n" : "") + "if (water > 0.5) {\n"
                + normals(wakes, rain, "newNormal", "normal", "worldPos", "normalize(viewPos)")
                + "}\n";
            if (rain) {
                end = source.indexOf(';', anchor.end()) + 1;
                if (end == 0) return source;
                insertion += source.substring(anchor.start(), end) + "\nfresnel = mix(fresnel, 1.0, aetGlint);\n";
            }
        }
        int start = anchor.start();
        if (start < main.end() || anchor.find()) return source;
        return source.substring(0, mainStart) + (wakes ? WAKE : "")
            + (rain ? RAIN : "")
            + "\n"
            + source.substring(mainStart, start)
            + insertion
            + source.substring(end);
    }

    private static String normals(boolean wakes, boolean rain, String normal, String geo, String position,
        String view) {
        String args = "(" + normal
            + ", "
            + geo
            + ", "
            + position
            + ", mat3(gbufferModelViewInverse), mat3(gbufferModelView));\n";
        String result = wakes ? normal + " = aetWakeNormal" + args : "";
        if (rain) {
            result += "vec3 aetDryN = " + normal
                + ";\n"
                + normal
                + " = aetRainNormal"
                + args
                + "aetGlint = aetRainGlint("
                + normal
                + " - aetDryN, "
                + view
                + ");\n";
        }
        return result;
    }

    private static String loadFunctions(String name) {
        try (InputStream stream = WakeShaderAdapter.class
            .getResourceAsStream("/assets/anextratouch/shaders/" + name + ".glsl")) {
            if (stream == null) throw new IOException("Missing " + name + " shader resource");
            return IOUtils.toString(stream, StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load experimental " + name + " shader", e);
        }
    }
}
