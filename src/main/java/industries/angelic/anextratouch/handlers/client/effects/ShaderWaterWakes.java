package industries.angelic.anextratouch.handlers.client.effects;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.WeakHashMap;

import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import industries.angelic.anextratouch.AnExtraTouch;
import industries.angelic.anextratouch.Config;
import industries.angelic.anextratouch.compat.EtFuturumBoatCompat;
import industries.angelic.anextratouch.compat.ThaumicHorizonsBoatCompat;
import industries.angelic.anextratouch.handlers.client.effects.water.GpuRippleField;
import industries.angelic.anextratouch.handlers.client.effects.water.RippleField;
import industries.angelic.anextratouch.handlers.client.effects.water.WakeField;
import industries.angelic.anextratouch.util.SwimBobTracker;

/** Owns the simulation and upload, without linking Angelica on clients that do not have it. */
@SideOnly(Side.CLIENT)
public final class ShaderWaterWakes {

    public static final ShaderWaterWakes INSTANCE = new ShaderWaterWakes();
    private final WeakHashMap<Entity, Motion> motions = new WeakHashMap<Entity, Motion>();
    private World world;
    private WakeField field;
    private GpuRippleField gpu;
    private boolean gpuRequested;
    private boolean gpuFailed;
    private boolean loggedCompute;
    private ShortBuffer pixels;
    private ByteBuffer upload;
    private final int[] region = new int[4];
    private int texture;
    private int textureSize;
    private int quality = -1;
    private int scan;
    private int tick;
    private boolean dirty;
    private boolean supported;
    private float partialTicks;

    private ShaderWaterWakes() {}

    public static boolean isActive() {
        return Config.shaderWaterWakes && INSTANCE.supported && AngelicaShaderHelper.isShaderPackInUse();
    }

    public void setSupported(boolean value) {
        supported = value;
        if (!value) {
            reset();
            if (texture != 0) GL11.glDeleteTextures(texture);
            texture = textureSize = 0;
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!isActive() || mc.theWorld == null || mc.renderViewEntity == null) {
            reset();
            return;
        }
        if (mc.isGamePaused()) return;
        Entity viewer = mc.renderViewEntity;
        int x = MathHelper.floor_double(viewer.posX) - WakeField.WIDTH / 2;
        int z = MathHelper.floor_double(viewer.posZ) - WakeField.WIDTH / 2;
        boolean fresh = world != mc.theWorld || field == null
            || quality != Config.shaderWaterWakeQuality
            || gpuRequested != Config.shaderWaterWakeGpu;
        if (fresh) {
            reset();
            world = mc.theWorld;
            quality = Config.shaderWaterWakeQuality;
            gpuRequested = Config.shaderWaterWakeGpu;
            if (gpuRequested && !gpuFailed && supportsCompute()) {
                gpu = new GpuRippleField(quality, x, z);
                field = gpu;
            } else {
                field = new RippleField(quality, x, z);
                upload = BufferUtils.createByteBuffer(field.size * field.size * 8);
                pixels = upload.asShortBuffer();
            }
        }
        tick++;
        field.moveTo(x, z);
        boolean wasActive = field.isActive();
        field.beginTick();
        // Local player first, then at most 31 nearby emitters. Work stays bounded in mob farms.
        int budget = 32;
        Entity local = mc.thePlayer;
        if (local != null && local.ridingEntity != null) local = local.ridingEntity;
        if (local != null && sample(local)) budget--;
        for (Object object : world.loadedEntityList) {
            if (budget == 0) break;
            if (object instanceof Entity && object != local && sample((Entity) object)) budget--;
        }
        // The contact scan has populated the five-block neighborhood around each
        // new impulse. Only moving water needs a rolling refresh of the wider banks.
        if (!wasActive && !field.isActive()) return;
        for (int i = 0; i < 128; i++) {
            int column = scan++ & (WakeField.WIDTH * WakeField.WIDTH - 1);
            refreshColumn(x + column % WakeField.WIDTH, z + column / WakeField.WIDTH, (int) viewer.posY);
        }
        if (gpu == null) {
            field.advance();
            dirty = true;
        } else {
            try {
                gpu.advance();
                if (!wasActive && gpu.isActive() && !loggedCompute) {
                    loggedCompute = true;
                    AnExtraTouch.LOG.info("Running shader water wakes on the GPU");
                }
            } catch (RuntimeException | LinkageError failure) {
                gpuFailed = true;
                AnExtraTouch.LOG.warn("GPU wake simulation unavailable, switching to CPU", failure);
                reset();
            }
        }
    }

    private static boolean supportsCompute() {
        int major = GL11.glGetInteger(GL30.GL_MAJOR_VERSION);
        return major > 4 || major == 4 && GL11.glGetInteger(GL30.GL_MINOR_VERSION) >= 3;
    }

    private void refreshColumn(int x, int z, int nearY) {
        float y = -1;
        if (world.blockExists(x, Math.max(0, Math.min(255, nearY)), z)) {
            float old = field.waterAt(x, z);
            if (old >= 0) y = surface(x, (int) old, z);
            if (y < 0) {
                for (int d = 0; d <= 8 && y < 0; d++) {
                    y = surface(x, nearY - d, z);
                    if (y < 0 && d > 0) y = surface(x, nearY + d, z);
                }
            }
        }
        field.setWater(x, z, y);
    }

    private float surface(int x, int y, int z) {
        if (y < 0 || y > 254 || !world.blockExists(x, y, z)) return -1;
        if (world.getBlock(x, y, z)
            .getMaterial() != Material.water || world.getBlock(x, y + 1, z)
                .getMaterial()
                .isLiquid())
            return -1;
        // Flowing falls need a different surface parameterization. Keep their existing rendering.
        if (world.getBlockMetadata(x, y, z) != 0) return -1;
        return (float) WetnessFluidHelper.getWettableFluidSurfaceY(world, x, y, z);
    }

    private boolean sample(Entity entity) {
        boolean boat = entity instanceof EntityBoat || EtFuturumBoatCompat.isBoat(entity)
            || ThaumicHorizonsBoatCompat.isBoat(entity);
        if (entity.isDead || entity.ridingEntity != null
            || !(boat || entity instanceof EntityLivingBase || entity instanceof EntityItem)) return false;
        int x = MathHelper.floor_double(entity.posX), z = MathHelper.floor_double(entity.posZ);
        if (x < field.originX + 2 || x >= field.originX + WakeField.WIDTH - 2
            || z < field.originZ + 2
            || z >= field.originZ + WakeField.WIDTH - 2) return false;
        Motion motion = motions.get(entity);
        if (motion == null) {
            motion = new Motion(entity);
            motions.put(entity, motion);
        }
        double dx = entity.posX - motion.x, dz = entity.posZ - motion.z;
        double dy = entity.boundingBox.minY - motion.y;
        float y = -1;
        for (int by = (int) Math.floor(entity.boundingBox.minY - 0.5); by
            <= Math.min(255, Math.ceil(entity.boundingBox.maxY)); by++) {
            y = surface(x, by, z);
            if (y >= 0) break;
        }
        boolean contact = y >= 0 && entity.boundingBox.maxY > y && entity.boundingBox.minY < y + 0.4;
        // Ignore gaps in tracking (mounting, leaving the field, or missing the emitter budget).
        double travel = dx * dx + dz * dz;
        if (contact && motion.lastTick == tick - 1 && travel + dy * dy < 16) {
            float impact = !motion.contact ? (float) Math.max(0, -dy * 20 - 1) : 0;
            float radius = boat ? 0.65F : entity instanceof EntityItem ? 0.18F : 0.4F;
            boolean swimming = !boat && entity instanceof EntityLivingBase
                && !entity.onGround
                && entity.boundingBox.minY < y
                && !(entity instanceof EntityPlayer && ((EntityPlayer) entity).capabilities.isFlying);
            double stroke = motion.stroke(swimming, dy);
            boolean moving = travel > 1.0E-8 || impact > 0;
            if (moving || stroke > 0) {
                // Populate the contact neighborhood only when adding an impulse.
                for (int oz = -2; oz <= 2; oz++) {
                    for (int ox = -2; ox <= 2; ox++) refreshColumn(x + ox, z + oz, (int) y);
                }
                if (stroke > 0) field.swimStroke(entity.posX, entity.posZ, y, stroke, radius);
                if (moving) trail(motion, dx, dz, y, impact, radius);
            }
        } else {
            motion.resetStroke();
        }
        motion.lastTick = tick;
        motion.x = entity.posX;
        motion.z = entity.posZ;
        motion.y = entity.boundingBox.minY;
        motion.contact = contact;
        return contact;
    }

    private void trail(Motion motion, double dx, double dz, float y, float impact, float radius) {
        // Three positions bridge each game tick.
        for (int i = 1; i <= 3; i++) {
            double fraction = i / 3.0;
            field.disturb(
                motion.x + dx * fraction,
                motion.z + dz * fraction,
                y,
                (float) dx * 20,
                (float) dz * 20,
                impact / 3,
                radius);
        }
    }

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (!Minecraft.getMinecraft()
            .isGamePaused()) partialTicks = event.renderTickTime;
        if (!isActive() || Minecraft.getMinecraft().theWorld != world) reset();
    }

    private void reset() {
        if (world == null && field == null) return;
        if (gpu != null) gpu.close();
        gpu = null;
        world = null;
        field = null;
        pixels = null;
        upload = null;
        motions.clear();
        dirty = false;
        scan = 0;
        if (texture != 0) GL11.glDeleteTextures(texture);
        texture = textureSize = 0;
    }

    public WakeField field() {
        return field;
    }

    public float interpolation() {
        return partialTicks;
    }

    /** Called by Angelica's sampler supplier; restore the texture binding it inherited. */
    public int texture() {
        if (gpu != null) return gpu.texture();
        int size = field == null ? 1 : field.size;
        if (texture != 0 && !dirty && textureSize == size) return texture;
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            if (texture == 0) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (textureSize != size) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL30.GL_RGBA16F,
                    size,
                    size,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_FLOAT,
                    (FloatBuffer) null);
                textureSize = size;
                if (field != null) ((RippleField) field).markAllDirty();
            }
            if (field == null) {
                GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    1,
                    1,
                    GL11.GL_RGBA,
                    GL11.GL_FLOAT,
                    BufferUtils.createByteBuffer(16));
            } else if (((RippleField) field).writeTexture(pixels, region)) {
                // Only the texels that changed, as half floats: the texture stores half floats anyway.
                upload.clear();
                upload.limit(region[2] * region[3] * 8);
                GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    region[0],
                    region[1],
                    region[2],
                    region[3],
                    GL11.GL_RGBA,
                    GL30.GL_HALF_FLOAT,
                    upload);
            }
            dirty = false;
            return texture;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, binding);
        }
    }

    private static final class Motion {

        double x, y, z;
        boolean contact;
        int lastTick, cooldown;
        final SwimBobTracker swimBob = new SwimBobTracker();

        double stroke(boolean swimming, double dy) {
            if (!swimming || !contact) {
                resetStroke();
                return 0;
            }
            // Closely spaced crests can cancel at low density. Wait for one block of
            // travel before accepting another upstroke, tracking the bob throughout.
            if (cooldown > 0) cooldown--;
            double rise = swimBob.update(dy);
            if (rise == 0 || cooldown > 0) return 0;
            cooldown = WakeField.STROKE_INTERVAL;
            return rise;
        }

        void resetStroke() {
            swimBob.reset();
            cooldown = 0;
        }

        Motion(Entity entity) {
            x = entity.posX;
            y = entity.boundingBox.minY;
            z = entity.posZ;
        }
    }
}
