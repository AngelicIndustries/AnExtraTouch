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
    private static final Pattern REFRACTION = Pattern
        .compile("\\brefraction\\s*=\\s*vec3\\s*\\(\\s*\\(\\s*newNormal\\.xy\\s*-\\s*normal\\.xy");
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
        int start, end;
        if (anchor.find() && source.contains("worldGeoNormal") && source.contains("fresnelM")) {
            start = end = anchor.start();
            // Complementary computes the reflection weight before the material normal.
            // Scale the rain glint in transparent shallows without changing the water opacity.
            insertion = "if (mat == 32000) {\nvec3 aetN = normalM;\n" + (wakes
                ? "float aetCrest;\naetN = aetWakeNormal(aetN, geoNormal, playerPos, mat3(gbufferModelViewInverse), mat3(gbufferModelView), 1.6, aetCrest);\n"
                    + "float aetTilt = dot(aetN - normalM, nViewPos);\n"
                    + "float aetFacing = clamp(fresnel + aetTilt, 0.0, 1.0);\n"
                    + "fresnelM = clamp(fresnelM + (aetFacing * aetFacing * aetFacing - fresnel * fresnel * fresnel), 0.0, 1.0);\n"
                    + "fresnelM = mix(fresnelM, 1.0, aetCrest);\n"
                : "")
                + (rain
                    ? "float aetGlint;\n" + rain("aetN", "geoNormal", "playerPos", "nViewPos")
                        + "color.rgb += vec3(aetGlint * (1.1 + 2.8 * max(0.0, 1.0 - 2.0 * color.a)));\n"
                        + "fresnelM = mix(fresnelM, 1.0, aetGlint);\n"
                    : "")
                + "if (any(notEqual(aetN, normalM))) { normalM = aetN;\n"
                + "fresnel = clamp(1.0 + dot(normalM, nViewPos), 0.0, 1.0);\n"
                + "}\n}\n";
        } else {
            anchor = BSL.matcher(source);
            if (!anchor.find() || anchor.start() < main.end()
                || !source.contains("GetWaterNormal")
                || !source.contains("float water")) return source;
            start = anchor.start();
            end = source.indexOf(';', anchor.end()) + 1;
            if (end == 0) return source;

            // BSL may write refraction before Fresnel. Perturb the water once, before either use.
            Matcher refraction = REFRACTION.matcher(source)
                .region(main.end(), start);
            if (wakes && refraction.find()) {
                start = refraction.start();
                if (refraction.find()) return source;
            }
            insertion = (wakes ? "float aetCrest = 0.0;\nif (water > 0.5) {\n"
                + "newNormal = aetWakeNormal(newNormal, normal, worldPos, mat3(gbufferModelViewInverse), mat3(gbufferModelView), 1.35, aetCrest);\n"
                + "}\n" : "")
                + source.substring(start, anchor.start())
                + (rain
                    ? "float aetGlint = 0.0;\nif (water > 0.5) {\n"
                        + rain("newNormal", "normal", "worldPos", "normalize(viewPos)")
                        + "}\n"
                    : "")
                + source.substring(anchor.start(), end)
                + "\n"
                + (wakes ? "fresnel = mix(fresnel, 1.0, aetCrest);\n" : "")
                + (rain ? "fresnel = mix(fresnel, 1.0, aetGlint);\n" : "");
        }
        if (start < main.end() || anchor.find()) return source;
        return source.substring(0, mainStart) + (wakes ? WAKE : "")
            + (rain ? RAIN : "")
            + "\n"
            + source.substring(mainStart, start)
            + insertion
            + source.substring(end);
    }

    private static String rain(String normal, String geo, String position, String view) {
        return "vec3 aetDryN = " + normal
            + ";\n"
            + normal
            + " = aetRainNormal("
            + normal
            + ", "
            + geo
            + ", "
            + position
            + ", mat3(gbufferModelViewInverse), mat3(gbufferModelView));\n"
            + "aetGlint = aetRainGlint("
            + normal
            + " - aetDryN, "
            + view
            + ");\n";
    }

    private static String loadFunctions(String name) {
        try (InputStream stream = WakeShaderAdapter.class
            .getResourceAsStream("/assets/anextratouch/shaders/" + name + ".glsl")) {
            if (stream == null) throw new IOException("Missing " + name + " shader resource");
            return IOUtils.toString(stream, StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load " + name + " shader", e);
        }
    }
}
