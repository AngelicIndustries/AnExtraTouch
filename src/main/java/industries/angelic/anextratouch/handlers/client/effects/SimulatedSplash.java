package industries.angelic.anextratouch.handlers.client.effects;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Experimental entry splash played from a flipbook of a baked fluid simulation: a crown, then a jet that breaks into
 * spray. The side view faces the camera; the top view fades in as the camera looks down on it.
 */
@SideOnly(Side.CLIENT)
final class SimulatedSplash {

    static final ResourceLocation TEXTURE = new ResourceLocation(
        "anextratouch",
        "textures/particles/water_splash/simulated.png");
    static final int FRAMES = 64;
    private static final int COLUMNS = 8;
    private static final int ROWS = 2 * FRAMES / COLUMNS;
    // Side frames fill the top half of the atlas, top-down frames the bottom half.
    private static final int TOP_ROW = FRAMES / COLUMNS;
    private static final float CELL_U = 1.0F / COLUMNS;
    private static final float CELL_V = 1.0F / ROWS;
    private static final int TILE = 128;
    private static final float INSET_U = 0.5F / (TILE * COLUMNS), INSET_V = 0.5F / (TILE * ROWS);
    // The frames cover 2 m of a splash made by a drop 0.4 m wide that played for 31 ticks.
    private static final float FRAME_METRES = 2.0F;
    private static final float SOURCE_WIDTH = 0.4F;
    private static final float SOURCE_TICKS = 31.0F;
    // The water line sits this far above the bottom of a side frame.
    private static final float WATER_LINE = 0.03F;

    final World world;
    final double x, y, z;
    final float r, g, b;
    final float size;
    final int lifetime;
    int age, prevAge;
    int brightness;
    boolean visible;

    SimulatedSplash(World world, double x, double y, double z, float width, float speed, float[] rgb) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        float scale = scale(width, speed);
        size = FRAME_METRES * scale;
        // A bigger splash of the same shape takes longer: time grows with the square root of its size.
        lifetime = Math.max(12, Math.round(SOURCE_TICKS * (float) Math.sqrt(scale)));
        // Thrown water is full of air, so it reads lighter than the water it came from.
        r = rgb[0] + (1.0F - rgb[0]) * 0.7F;
        g = rgb[1] + (1.0F - rgb[1]) * 0.7F;
        b = rgb[2] + (1.0F - rgb[2]) * 0.7F;
        refreshLight();
    }

    /** Size relative to the simulated splash: wider and faster entries throw bigger ones. */
    static float scale(float width, float speed) {
        float widthScale = Math.max(0.4F, Math.min(3.0F, width / SOURCE_WIDTH));
        return widthScale * (0.55F + 0.45F * Math.min(1.0F, speed / 0.8F));
    }

    /** The flipbook position at a point of the splash's life, 0 to 1: frame and the fraction towards the next. */
    static float framePosition(float progress) {
        return Math.max(0.0F, Math.min(FRAMES - 1, progress * (FRAMES - 1)));
    }

    void refreshLight() {
        if (world == null) return;
        brightness = world.getLightBrightnessForSkyBlocks(
            MathHelper.floor_double(x),
            MathHelper.floor_double(y),
            MathHelper.floor_double(z),
            0);
    }

    boolean tick() {
        prevAge = age;
        age++;
        if (age % 4 == 0) refreshLight();
        return age < lifetime;
    }

    double halfSize() {
        return size * 0.5D;
    }

    /**
     * The side view faces the camera, turned about the vertical. Up close a flat flipbook reads as a slide show, so it
     * fades out as the camera comes into the splash, as the player's own does in first person.
     */
    void render(Tessellator t, double camX, double camY, double camZ, float partialTicks) {
        float progress = (prevAge + (age - prevAge) * partialTicks) / lifetime;
        if (progress >= 1.0F) return;
        float position = framePosition(progress);
        int frame = (int) position;
        int next = Math.min(FRAMES - 1, frame + 1);
        float blend = position - frame;
        // A short fade at both ends hides the cut into and out of the flipbook.
        float fade = Math.min(1.0F, Math.min(progress * 12.0F, (1.0F - progress) * 8.0F));
        double ox = x - camX, oy = y - camY, oz = z - camZ;
        double horizontal = Math.sqrt(ox * ox + oz * oz);
        float near = size * 0.4F;
        // How steeply the camera looks down on the splash, 0 level to 1 straight down.
        double reach = Math.max(horizontal, near);
        float down = (float) (-oy / Math.sqrt(reach * reach + oy * oy));
        float sideAlpha = fade * (1.0F - smooth(0.55F, 0.9F, down)) * closeFade((float) horizontal);
        float topAlpha = fade * smooth(0.35F, 0.75F, down);
        t.setBrightness(brightness);
        t.setNormal(0.0F, 1.0F, 0.0F);
        float half = size * 0.5F;
        if (sideAlpha > 0.01F && horizontal > 1.0E-4D) {
            double rx = -oz / horizontal * half, rz = ox / horizontal * half;
            double bottom = oy - size * WATER_LINE, top = bottom + size;
            sideQuad(t, ox, oz, rx, rz, bottom, top, frame, sideAlpha * (1.0F - blend));
            if (blend > 0.01F) sideQuad(t, ox, oz, rx, rz, bottom, top, next, sideAlpha * blend);
        }
        if (topAlpha > 0.01F) {
            double h = oy + 0.02D;
            topQuad(t, ox, h, oz, half, frame, topAlpha * (1.0F - blend));
            if (blend > 0.01F) topQuad(t, ox, h, oz, half, next, topAlpha * blend);
        }
    }

    /** 0 with the camera in the splash, 1 once it stands clear of it. */
    float closeFade(float horizontal) {
        return smooth(size * 0.35F, size * 0.6F, horizontal);
    }

    private void sideQuad(Tessellator t, double cx, double cz, double rx, double rz, double bottom, double top,
        int frame, float alpha) {
        float u0 = (frame % COLUMNS) * CELL_U + INSET_U, u1 = u0 + CELL_U - 2 * INSET_U;
        float v0 = (frame / COLUMNS) * CELL_V + INSET_V, v1 = v0 + CELL_V - 2 * INSET_V;
        t.setColorRGBA_F(r, g, b, alpha);
        t.addVertexWithUV(cx - rx, bottom, cz - rz, u0, v1);
        t.addVertexWithUV(cx + rx, bottom, cz + rz, u1, v1);
        t.addVertexWithUV(cx + rx, top, cz + rz, u1, v0);
        t.addVertexWithUV(cx - rx, top, cz - rz, u0, v0);
    }

    private void topQuad(Tessellator t, double ox, double h, double oz, float half, int frame, float alpha) {
        float u0 = (frame % COLUMNS) * CELL_U + INSET_U, u1 = u0 + CELL_U - 2 * INSET_U;
        float v0 = (TOP_ROW + frame / COLUMNS) * CELL_V + INSET_V, v1 = v0 + CELL_V - 2 * INSET_V;
        t.setColorRGBA_F(r, g, b, alpha);
        t.addVertexWithUV(ox - half, h, oz + half, u0, v1);
        t.addVertexWithUV(ox + half, h, oz + half, u1, v1);
        t.addVertexWithUV(ox + half, h, oz - half, u1, v0);
        t.addVertexWithUV(ox - half, h, oz - half, u0, v0);
    }

    private static float smooth(float edge0, float edge1, float value) {
        float t = Math.max(0.0F, Math.min(1.0F, (value - edge0) / (edge1 - edge0)));
        return t * t * (3.0F - 2.0F * t);
    }
}
