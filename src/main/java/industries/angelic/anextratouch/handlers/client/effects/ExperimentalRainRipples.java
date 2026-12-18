package industries.angelic.anextratouch.handlers.client.effects;

import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import industries.angelic.anextratouch.Config;
import industries.angelic.anextratouch.handlers.client.effects.water.RainRippleField;

/** Shares the ordinary rain sampler, including its biome, roof and particle checks. */
public final class ExperimentalRainRipples {

    static final ExperimentalRainRipples INSTANCE = new ExperimentalRainRipples();

    private World world;
    private RainRippleField field;
    private IntBuffer upload;
    private boolean supported;
    private boolean dirty;
    private int texture;

    private ExperimentalRainRipples() {}

    public static void release() {
        INSTANCE.supported = false;
        INSTANCE.reset();
        if (INSTANCE.texture != 0) GL11.glDeleteTextures(INSTANCE.texture);
        INSTANCE.texture = 0;
        INSTANCE.upload = null;
    }

    private void reset() {
        field = null;
        world = null;
    }

    void setSupported() {
        supported = true;
    }

    RainRippleField field() {
        if (!Config.experimentalRainRipples || !Config.rainRipplesEnabled || world != Minecraft.getMinecraft().theWorld)
            return null;
        return field;
    }

    RainRippleField beginTick(Minecraft mc) {
        if (!supported || !Config.experimentalRainRipples
            || !Config.rainRipplesEnabled
            || mc.theWorld == null
            || mc.renderViewEntity == null
            || !AngelicaShaderHelper.isShaderPackInUse()) {
            reset();
            return null;
        }
        if (world != mc.theWorld) reset();
        if (field == null) {
            if (mc.theWorld.getRainStrength(1) <= 0) return null;
            world = mc.theWorld;
            field = new RainRippleField();
        }
        int half = RainRippleField.SIZE / 4;
        field.advance(
            MathHelper.floor_double(mc.renderViewEntity.posX) - half,
            MathHelper.floor_double(mc.renderViewEntity.posZ) - half);
        dirty = true;
        return field;
    }

    // One 9 KiB upload per active tick. Bind a complete texture even in dry weather.
    int texture() {
        if (texture != 0 && (!dirty || field == null || !field.isActive())) return texture;
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int size = RainRippleField.SIZE;
        try {
            if (texture == 0) {
                upload = BufferUtils.createIntBuffer(size * size);
                texture = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    size,
                    size,
                    0,
                    GL11.GL_RGBA,
                    GL12.GL_UNSIGNED_INT_8_8_8_8,
                    (IntBuffer) null);
            } else {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            }
            if (field != null && field.isActive()) {
                upload.clear();
                upload.put(field.pixels());
                upload.flip();
                GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    size,
                    size,
                    GL11.GL_RGBA,
                    GL12.GL_UNSIGNED_INT_8_8_8_8,
                    upload);
            }
            dirty = false;
            return texture;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, binding);
        }
    }
}
