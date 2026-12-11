package industries.angelic.anextratouch.handlers.client.effects;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.ClippingHelperImpl;
import net.minecraft.client.renderer.culling.Frustrum;
import net.minecraft.entity.Entity;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The camera of the frame being drawn, so surface effects skip what it cannot see. */
@SideOnly(Side.CLIENT)
public final class EffectView {

    private static Frustrum frustum;
    private static boolean ready;
    static double x;
    static double y;
    static double z;

    private EffectView() {}

    /** Reads the current camera matrices. Call once per frame, where they are the world camera's. */
    public static void begin(float partialTicks) {
        Entity viewer = Minecraft.getMinecraft().renderViewEntity;
        ready = viewer != null;
        if (!ready) return;
        x = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * partialTicks;
        y = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * partialTicks;
        z = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * partialTicks;
        // Frustrum's constructor refreshes the shared clipping helper; later frames refresh it directly.
        if (frustum == null) frustum = new Frustrum();
        else ClippingHelperImpl.getInstance();
        frustum.setPosition(x, y, z);
    }

    /** Without a camera this frame, everything counts as visible. */
    static boolean isVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return !ready || frustum.isBoxInFrustum(minX, minY, minZ, maxX, maxY, maxZ);
    }

    static double distanceSq(double px, double py, double pz) {
        double dx = px - x, dy = py - y, dz = pz - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
