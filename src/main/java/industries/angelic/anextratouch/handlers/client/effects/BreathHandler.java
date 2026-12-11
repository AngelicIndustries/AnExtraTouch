package industries.angelic.anextratouch.handlers.client.effects;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.passive.EntityHorse;
import net.minecraft.entity.passive.EntitySheep;
import net.minecraft.entity.passive.EntityWaterMob;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.fluids.IFluidBlock;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import industries.angelic.anextratouch.AnExtraTouch;
import industries.angelic.anextratouch.Config;

@SideOnly(Side.CLIENT)
public class BreathHandler {

    private static final ResourceLocation PARTICLE_TEX = new ResourceLocation("textures/particle/particles.png");
    private final List<FrostBreathFX> breathParticles = new ArrayList<>();
    /**
     * Only the nearest few mobs breathe, and the particles are capped: a world where every mob breathes had over two
     * thousand puffs at once.
     */
    private static final int MAX_BREATHERS = 16, MAX_PARTICLES = 384;
    private final EntityLivingBase[] breathers = new EntityLivingBase[MAX_BREATHERS];
    private final double[] breatherDistances = new double[MAX_BREATHERS];
    private int breatherCount;
    /**
     * For the "cold" dimension mode: how far around the head ice and snow count, how many blocks of it make breath
     * show, and how long a look holds, in ticks.
     */
    private static final int COLD_RADIUS = 3, COLD_BLOCKS = 4, COLD_CHECK_TICKS = 20;
    /** Each entity's last look for ice and snow: the world time, and 1 if it found enough. */
    private final Map<EntityLivingBase, long[]> coldChecks = new WeakHashMap<>();

    @SubscribeEvent
    public void onLivingUpdate(LivingEvent.LivingUpdateEvent event) {
        if (!Config.breathEnabled) {
            return;
        }
        if (!event.entity.worldObj.isRemote) {
            return;
        }
        if (!(event.entity instanceof EntityLivingBase)) {
            return;
        }
        EntityLivingBase living = (EntityLivingBase) event.entity;

        // Breathing rhythm: active for 3 out of 8 cycles of 10 ticks each
        // Multiplying entity ID by a prime for better phase distribution (like DS)
        int tickCount = event.entity.ticksExisted + event.entity.getEntityId() * 311;
        if ((tickCount / 10) % 8 >= 3) {
            return;
        }

        if (breathParticles.size() >= MAX_PARTICLES || !isBreather(living)) {
            return;
        }

        if (isInLiquid(living)) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.renderViewEntity == null) {
            return;
        }
        double distSq = event.entity.getDistanceSqToEntity(mc.renderViewEntity);
        if (distSq > (double) Config.breathRenderDistance * Config.breathRenderDistance) {
            return;
        }

        int dimId = event.entity.worldObj.provider.dimensionId;
        String dimMode = AnExtraTouch.vic.breath.getBreathDimensionMode(dimId);
        if ("never".equals(dimMode)) {
            return;
        }

        // Skip if head is lowered (eating animation)
        if (event.entity instanceof EntitySheep && ((EntitySheep) event.entity).func_70890_k(0) != 0.0f) {
            return;
        }
        if (event.entity instanceof EntityHorse && ((EntityHorse) event.entity).isEatingHaystack()) {
            return;
        }

        // Biome/altitude check (skip in "always" mode; "cold" only asks for ice or snow nearby)
        if ("cold".equals(dimMode)) {
            if (!nearIceOrSnow(living)) {
                return;
            }
        } else if (!"always".equals(dimMode)) {
            int bx = MathHelper.floor_double(event.entity.posX);
            int by = MathHelper.floor_double(event.entity.boundingBox.minY);
            int bz = MathHelper.floor_double(event.entity.posZ);
            BiomeGenBase biome = event.entity.worldObj.getBiomeGenForCoords(bx, bz);
            if (!shouldShowBreathForClimate(biome, bx, by, bz)) {
                return;
            }
        }

        // Look vector
        float yawRad = (float) Math.toRadians(living.rotationYawHead);
        float pitchRad = (float) Math.toRadians(event.entity.rotationPitch);
        double cosYaw = MathHelper.cos(-yawRad - (float) Math.PI);
        double sinYaw = MathHelper.sin(-yawRad - (float) Math.PI);
        double cosPitch = -MathHelper.cos(-pitchRad);
        double sinPitch = MathHelper.sin(-pitchRad);
        Vec3 look = Vec3.createVectorHelper(sinYaw * cosPitch, sinPitch, cosYaw * cosPitch);
        boolean baby = living.isChild();
        Class<?> clazz = event.entity.getClass();

        double upOffset = baby ? AnExtraTouch.vic.breath.babyBreathUpOffsets.getFloat(clazz)
            : AnExtraTouch.vic.breath.breathUpOffsets.getFloat(clazz);
        double forwardDist = baby ? AnExtraTouch.vic.breath.babyBreathForwardDists.getFloat(clazz)
            : AnExtraTouch.vic.breath.breathForwardDists.getFloat(clazz);

        double eyeX = event.entity.posX;
        double eyeY = event.entity.boundingBox.minY + event.entity.height;
        double eyeZ = event.entity.posZ;

        double x = eyeX + look.xCoord * forwardDist;
        double y = eyeY + upOffset + look.yCoord * forwardDist;
        double z = eyeZ + look.zCoord * forwardDist;

        // Trajectory: look direction rotated randomly 0-2 radians on each axis (wide spread like DS)
        Random rand = event.entity.worldObj.rand;
        Vec3 trajectory = rotateVec(look, rand.nextFloat() * 2.0f, rand.nextFloat() * 2.0f);
        double len = Math.sqrt(
            trajectory.xCoord * trajectory.xCoord + trajectory.yCoord * trajectory.yCoord
                + trajectory.zCoord * trajectory.zCoord);
        if (len > 0) {
            trajectory = Vec3
                .createVectorHelper(trajectory.xCoord / len, trajectory.yCoord / len, trajectory.zCoord / len);
        }

        double speed = 0.01;
        double vx = trajectory.xCoord * speed;
        double vy = trajectory.yCoord * speed;
        double vz = trajectory.zCoord * speed;

        FrostBreathFX particle = new FrostBreathFX(event.entity.worldObj, x, y, z, vx, vy, vz, baby);
        breathParticles.add(particle);
    }

    private boolean isBreather(EntityLivingBase entity) {
        for (int i = 0; i < breatherCount; i++) {
            if (breathers[i] == entity) return true;
        }
        return false;
    }

    /** Picks the nearest mobs that may breathe, once a tick before entities update. */
    private void selectBreathers(Minecraft mc) {
        for (int i = 0; i < breatherCount; i++) breathers[i] = null;
        breatherCount = 0;
        Entity viewer = mc.renderViewEntity;
        if (viewer == null) return;
        double range = (double) Config.breathRenderDistance * Config.breathRenderDistance;
        for (Object object : mc.theWorld.loadedEntityList) {
            if (!(object instanceof EntityLivingBase) || ((Entity) object).isDead) continue;
            EntityLivingBase living = (EntityLivingBase) object;
            if (!AnExtraTouch.vic.breath.breathUpOffsets.containsKey(living.getClass())) continue;
            // Per entity rather than per class: a zombie horse is a horse.
            if (!Config.breathUndead && living.isEntityUndead()) continue;
            // Fish and squid don't breathe air, even when they leap out of the water.
            if (living instanceof EntityWaterMob || living.canBreatheUnderwater()) continue;
            double distanceSq = living.getDistanceSqToEntity(viewer);
            if (distanceSq > range) continue;
            if (breatherCount < MAX_BREATHERS) {
                breathers[breatherCount] = living;
                breatherDistances[breatherCount++] = distanceSq;
                continue;
            }
            int farthest = 0;
            for (int i = 1; i < MAX_BREATHERS; i++) {
                if (breatherDistances[i] > breatherDistances[farthest]) farthest = i;
            }
            if (distanceSq < breatherDistances[farthest]) {
                breathers[farthest] = living;
                breatherDistances[farthest] = distanceSq;
            }
        }
    }

    /** Whether enough ice or snow lies around the entity's head, looked up at most once a second. */
    private boolean nearIceOrSnow(EntityLivingBase entity) {
        long now = entity.worldObj.getTotalWorldTime();
        long[] check = coldChecks.get(entity);
        if (check != null && now - check[0] < COLD_CHECK_TICKS) {
            return check[1] != 0;
        }
        int cx = MathHelper.floor_double(entity.posX);
        int cy = MathHelper.floor_double(entity.boundingBox.minY + entity.height);
        int cz = MathHelper.floor_double(entity.posZ);
        int found = 0;
        for (int dx = -COLD_RADIUS; dx <= COLD_RADIUS && found < COLD_BLOCKS; dx++) {
            for (int dy = -COLD_RADIUS; dy <= COLD_RADIUS && found < COLD_BLOCKS; dy++) {
                for (int dz = -COLD_RADIUS; dz <= COLD_RADIUS && found < COLD_BLOCKS; dz++) {
                    Material material = entity.worldObj.getBlock(cx + dx, cy + dy, cz + dz)
                        .getMaterial();
                    if (material == Material.ice || material == Material.packedIce
                        || material == Material.snow
                        || material == Material.craftedSnow) {
                        found++;
                    }
                }
            }
        }
        coldChecks.put(entity, new long[] { now, found >= COLD_BLOCKS ? 1 : 0 });
        return found >= COLD_BLOCKS;
    }

    private static boolean shouldShowBreathForClimate(BiomeGenBase biome, int x, int y, int z) {
        if (AnExtraTouch.vic.breath.isColdBiome(biome)) {
            return true;
        }

        if (y >= Config.breathAltitudeThreshold) {
            return true;
        }

        return biome != null && biome.getFloatTemperature(x, 64, z) < Config.breathTemperatureThreshold;
    }

    private static boolean isInLiquid(EntityLivingBase entity) {
        AxisAlignedBB bb = entity.boundingBox;
        double boxMinX = bb.minX + 0.001D;
        double boxMinY = bb.minY + 0.4000000059604645D + 0.001D;
        double boxMinZ = bb.minZ + 0.001D;
        double boxMaxX = bb.maxX - 0.001D;
        double boxMaxY = bb.maxY - 0.4000000059604645D - 0.001D;
        double boxMaxZ = bb.maxZ - 0.001D;

        if (boxMaxX < boxMinX || boxMaxY < boxMinY || boxMaxZ < boxMinZ) {
            return false;
        }

        int minX = MathHelper.floor_double(boxMinX);
        int maxX = MathHelper.floor_double(boxMaxX + 1.0D);
        int minY = MathHelper.floor_double(boxMinY);
        int maxY = MathHelper.floor_double(boxMaxY + 1.0D);
        int minZ = MathHelper.floor_double(boxMinZ);
        int maxZ = MathHelper.floor_double(boxMaxZ + 1.0D);

        if (!entity.worldObj.checkChunksExist(minX, minY, minZ, maxX, maxY, maxZ)) {
            return false;
        }

        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    Block block = entity.worldObj.getBlock(x, y, z);
                    if (block.getMaterial()
                        .isLiquid() || block instanceof IFluidBlock) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            Minecraft mc = Minecraft.getMinecraft();
            if (Config.breathEnabled && mc.theWorld != null) {
                selectBreathers(mc);
            } else {
                for (int i = 0; i < breatherCount; i++) breathers[i] = null;
                breatherCount = 0;
            }
            return;
        }
        if (!Config.breathEnabled || breathParticles.isEmpty()) {
            if (!Config.breathEnabled) {
                breathParticles.clear();
            }
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) {
            breathParticles.clear();
            return;
        }

        Iterator<FrostBreathFX> it = breathParticles.iterator();
        while (it.hasNext()) {
            FrostBreathFX fx = it.next();
            if (fx == null || fx.isDead || fx.worldObj != mc.theWorld) {
                it.remove();
                continue;
            }
            fx.onUpdate();
            if (fx.isDead) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (!Config.breathEnabled || breathParticles.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        EntityLivingBase viewer = mc.renderViewEntity;
        if (viewer == null || mc.theWorld == null) {
            return;
        }

        float rotX = ActiveRenderInfo.rotationX;
        float rotZ = ActiveRenderInfo.rotationZ;
        float rotYZ = ActiveRenderInfo.rotationYZ;
        float rotXY = ActiveRenderInfo.rotationXY;
        float rotXZ = ActiveRenderInfo.rotationXZ;
        EntityFX.interpPosX = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * (double) event.partialTicks;
        EntityFX.interpPosY = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * (double) event.partialTicks;
        EntityFX.interpPosZ = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * (double) event.partialTicks;

        mc.getTextureManager()
            .bindTexture(PARTICLE_TEX);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glColor4f(1f, 1f, 1f, 1f);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.003921569f);

            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            for (FrostBreathFX fx : breathParticles) {
                if (fx == null || fx.isDead || fx.worldObj != mc.theWorld) {
                    continue;
                }
                tess.setBrightness(fx.getBrightnessForRender(event.partialTicks));
                fx.renderParticle(tess, event.partialTicks, rotX, rotXZ, rotZ, rotYZ, rotXY);
            }
            tess.draw();
        } finally {
            GL11.glPopAttrib();
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
        }
    }

    // Rotate a vector by yRot radians around Y axis, then xRot radians around X axis.
    private static Vec3 rotateVec(Vec3 v, float yRot, float xRot) {
        // Y rotation
        double cosY = MathHelper.cos(yRot);
        double sinY = MathHelper.sin(yRot);
        double rx = v.xCoord * cosY + v.zCoord * sinY;
        double ry = v.yCoord;
        double rz = -v.xCoord * sinY + v.zCoord * cosY;

        // X rotation
        double cosX = MathHelper.cos(xRot);
        double sinX = MathHelper.sin(xRot);
        double fx = rx;
        double fy = ry * cosX - rz * sinX;
        double fz = ry * sinX + rz * cosX;

        return Vec3.createVectorHelper(fx, fy, fz);
    }
}
