package industries.angelic.anextratouch.handlers.client.effects;

import net.coderbot.iris.gl.sampler.SamplerHolder;
import net.coderbot.iris.gl.uniform.UniformHolder;
import net.coderbot.iris.gl.uniform.UniformUpdateFrequency;
import net.coderbot.iris.uniforms.CameraUniforms;

import org.joml.Vector3d;
import org.joml.Vector4f;

import industries.angelic.anextratouch.Config;
import industries.angelic.anextratouch.handlers.client.effects.water.RainRippleField;
import industries.angelic.anextratouch.handlers.client.effects.water.WakeField;

/** Optional Angelica types live here, outside the manager loaded on every client. */
public final class AngelicaWakeBindings {

    private AngelicaWakeBindings() {}

    public static void samplers(SamplerHolder holder) {
        if (holder.hasSampler("aetRainField")
            && holder.addDynamicSampler(ShaderRainRipples.INSTANCE::texture, "aetRainField")) {
            ShaderRainRipples.INSTANCE.setSupported();
        }
        if (!holder.hasSampler("aetWakeField")) return;
        if (holder.addDynamicSampler(ShaderWaterWakes.INSTANCE::texture, "aetWakeField")) {
            ShaderWaterWakes.INSTANCE.setSupported(true);
        }
    }

    public static void rainUniforms(UniformHolder holder) {
        holder.uniform4f(UniformUpdateFrequency.PER_FRAME, "aetRainOrigin", () -> {
            RainRippleField field = ShaderRainRipples.INSTANCE.field();
            if (field == null || !field.isActive()) return new Vector4f();
            Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
            return new Vector4f(
                (float) (field.originX - camera.x),
                (float) -camera.y,
                (float) (field.originZ - camera.z),
                Config.waterRippleAlpha);
        });
        holder.uniform1f(
            UniformUpdateFrequency.PER_FRAME,
            "aetRainPartialTick",
            ShaderWaterWakes.INSTANCE::interpolation);
    }

    public static void uniforms(UniformHolder holder) {
        holder.uniform4f(UniformUpdateFrequency.PER_FRAME, "aetWakeOrigin", () -> {
            WakeField field = ShaderWaterWakes.INSTANCE.field();
            if (!ShaderWaterWakes.isActive() || field == null || !field.isActive()) return new Vector4f();
            Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
            // Use the actual camera and subtract in double precision, including Iris camera rebasing.
            return new Vector4f(
                (float) (field.originX - camera.x),
                (float) -camera.y,
                (float) (field.originZ - camera.z),
                1.0F / WakeField.WIDTH);
        });
        holder.uniform4f(UniformUpdateFrequency.PER_FRAME, "aetWakeBounds", () -> {
            WakeField field = ShaderWaterWakes.INSTANCE.field();
            if (field == null || !field.isActive()) return new Vector4f();
            return new Vector4f(field.sampleMinX(), field.sampleMinZ(), field.sampleMaxX(), field.sampleMaxZ());
        });
        holder.uniform4f(UniformUpdateFrequency.PER_FRAME, "aetWakeParameters", () -> {
            WakeField field = ShaderWaterWakes.INSTANCE.field();
            if (field == null) return new Vector4f();
            return new Vector4f(
                1.0F / field.size,
                ShaderWaterWakes.INSTANCE.interpolation(),
                field.samplesPerBlock * 0.5F * Config.shaderWaterWakeStrength,
                field.samplesPerBlock);
        });
    }
}
