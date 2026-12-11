package industries.angelic.anextratouch.handlers.client.effects;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.WeakHashMap;

import net.minecraft.block.BlockLiquid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import industries.angelic.anextratouch.Config;
import industries.angelic.anextratouch.compat.EtFuturumBoatCompat;
import industries.angelic.anextratouch.compat.ThaumicHorizonsBoatCompat;
import industries.angelic.anextratouch.util.SwimBobTracker;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

@SideOnly(Side.CLIENT)
public final class WakeTrailManager {

    public static final WakeTrailManager INSTANCE = new WakeTrailManager();

    private static final int NODE_RES = 16;
    private static final int NODE_POWER = 4;
    private static final int NODE_MASK = NODE_RES - 1;
    private static final int NODE_GRID = NODE_RES + 2;
    private static final int NODE_CELLS = NODE_GRID * NODE_GRID;
    private static final int MAX_AGE = 30;
    private static final int MAX_NODES = 192;
    private static final int FLOOD_FILL_DISTANCE = 2;
    private static final int FLOOD_FILL_TICK_DELAY = 2;
    private static final float SURFACE_OFFSET = 0.014F;
    private static final float SHADER_WAKE_NORMAL_SCALE = 0.08F;
    private static final float SHADER_WAKE_MAX_SLOPE = 0.12F;
    private static final float SHADER_FOAM_DENSITY = 0.45F;
    private static final int RENDER_GRID = NODE_RES + 1;
    private static final int BAND_COUNT = 9;
    private static final int RENDER_VERTEX_STRIDE = 5; // normal XYZ, foam density, wave activity
    private static final float INITIAL_STRENGTH = 20.0F;
    private static final float WAVE_PROPAGATION_FACTOR = 0.95F;
    private static final float WAVE_DECAY_FACTOR = 0.5F;
    private static final double TELEPORT_DISTANCE_SQ = 64.0D;
    private static final double MIN_TRAIL_DISTANCE = 0.025D;
    private static final float SWIM_BOB_WAKE_SOURCE_SCALE = 0.6F;
    private static final double MIN_SWIM_BOB_WAKE_VELOCITY = 0.28D; // 0.24D;
    private static final float SWIM_BOB_WAKE_STRENGTH = INITIAL_STRENGTH * 3F; // by default no multiplier
    private static final int FULL_BRIGHT = 15728880;
    private static final int MAX_WAKE_RENDER_BATCH_QUADS = 1800;
    private static final float PADDLE_STRENGTH = INITIAL_STRENGTH * 5.0F;
    private static final float[] COLOR_INTERVALS = new float[] { 0.05F, 0.15F, 0.2F, 0.35F, 0.52F, 0.6F, 0.7F, 0.9F };
    private static final int[][] WAKE_COLORS = new int[][] { { 0, 0, 0, 0 }, { 0x93, 0x99, 0xA6, 0x28 },
        { 0x9E, 0xA5, 0xB0, 0x64 }, { 0xC4, 0xCA, 0xD1, 0xB4 }, { 0, 0, 0, 0 }, { 0xC4, 0xCA, 0xD1, 0xB4 },
        { 0xFF, 0xFF, 0xFF, 0xFF }, { 0xC4, 0xCA, 0xD1, 0xB4 }, { 0x9E, 0xA5, 0xB0, 0x64 } };
    // The color intervals are bounds on 1 / (1 + exp(-0.1 * wave)). As wave heights, banding needs no exp().
    private static final double[] WAVE_BANDS = makeWaveBands();
    // Besides the local player and what it rides, only the nearest few entities in range make wakes.
    private static final double SOURCE_RANGE_SQ = 32.0D * 32.0D;
    private static final int MAX_SOURCES = 16;
    private static final double RENDER_DISTANCE_SQ = 64.0D * 64.0D;
    // Shader water normals at full detail near the camera, then a half and a quarter of it.
    private static final double FULL_DETAIL_DISTANCE_SQ = 16.0D * 16.0D;
    private static final double HALF_DETAIL_DISTANCE_SQ = 32.0D * 32.0D;
    private static final int FRAME_VERTEX_STRIDE = 4; // normal XYZ, wave activity
    private static final int UNBAKED = Integer.MIN_VALUE;

    private final Long2ObjectOpenHashMap<WakeNode> nodes = new Long2ObjectOpenHashMap<WakeNode>();
    private final WeakHashMap<Entity, Tracker> trackers = new WeakHashMap<Entity, Tracker>();
    private final List<WakeNode> floodNodes = new ArrayList<WakeNode>();
    private final ArrayDeque<WakeNode> nodePool = new ArrayDeque<WakeNode>(MAX_NODES);
    // Reused for each node, including samples from neighboring nodes at shared edges.
    private final float[] renderSamples = new float[NODE_CELLS];
    private final float[] renderFades = new float[NODE_CELLS];
    private final float[] frameVertices = new float[RENDER_GRID * RENDER_GRID * FRAME_VERTEX_STRIDE];
    // A constant: INSTANCE is built before the static color table.
    private final int[] bandAlphas = new int[BAND_COUNT];
    private final Entity[] sources = new Entity[MAX_SOURCES];
    private final double[] sourceDistances = new double[MAX_SOURCES];
    private final int[] freeFoamSlots = new int[MAX_NODES];
    private int freeFoamSlotCount;

    private enum WakeRenderPass {
        REGULAR,
        WATER,
        FOAM
    }

    private final EtFuturumBoatCompat.RowingTrailConsumer rowingTrailConsumer = new EtFuturumBoatCompat.RowingTrailConsumer() {

        @Override
        public void accept(double fromX, double fromZ, double toX, double toZ) {
            nodeTrail(rowingTrailWorld, fromX, fromZ, toX, toZ, rowingTrailY, PADDLE_STRENGTH, rowingTrailVelocity);
        }
    };
    private int stampId;
    private int inputStamp;
    private int tick;
    private boolean priorityInput;
    private World rowingTrailWorld;
    private int rowingTrailY;
    private double rowingTrailVelocity;

    private WakeTrailManager() {
        for (int slot = MAX_NODES - 1; slot >= 0; slot--) freeFoamSlots[freeFoamSlotCount++] = slot;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || !Config.waterWakesEnabled) {
            clearNodes();
            trackers.clear();
            return;
        }
        if (mc.isGamePaused()) {
            return;
        }

        tick++;
        tickNodes(mc.theWorld);
        inputStamp = nextStampId();
        spawnEntityWakes(mc);
        trimNodeCap();
    }

    boolean hasActiveWakes() {
        return !nodes.isEmpty();
    }

    public boolean renderShaderWaterInWorldPass(float partialTicks) {
        if (!Config.waterWakeShaderWater) return false;
        return renderPasses(partialTicks, true, false);
    }

    public void renderInWorldPass(float partialTicks, boolean shaderWaterRendered) {
        renderPasses(partialTicks, false, shaderWaterRendered);
    }

    private boolean renderPasses(float partialTicks, boolean waterPass, boolean shaderWaterRendered) {
        if (!Config.waterWakesEnabled || nodes.isEmpty()) {
            return false;
        }

        Minecraft mc = Minecraft.getMinecraft();
        Entity viewer = mc.renderViewEntity;
        if (viewer == null || mc.theWorld == null) {
            return false;
        }

        double camX = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * partialTicks;
        double camY = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * partialTicks;
        double camZ = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * partialTicks;
        cullNodes(mc.theWorld, camX, camY, camZ);

        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_CURRENT_BIT);
        try {
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.01F);
            // The water material participates in the real translucent surface depth. Only foam
            // uses the temporary opaque depth snapshot, with depth writes disabled.
            GL11.glDepthMask(waterPass);

            mc.entityRenderer.enableLightmap((double) partialTicks);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            if (waterPass) {
                AngelicaShaderHelper.WaterRenderScope waterScope = AngelicaShaderHelper.beginWaterRendering();
                if (waterScope == null) return false;
                try {
                    GL11.glShadeModel(GL11.GL_SMOOTH);
                    renderNodes(mc.theWorld, camX, camY, camZ, partialTicks, WakeRenderPass.WATER, true);
                    return true;
                } finally {
                    waterScope.close();
                }
            }

            AngelicaShaderHelper.WaterRenderScope overlayScope = !shaderWaterRendered ? null
                : AngelicaShaderHelper.beginOverlayRendering();
            try {
                if (shaderWaterRendered) {
                    updateFoamTiles(mc);
                    renderNodes(mc.theWorld, camX, camY, camZ, partialTicks, WakeRenderPass.FOAM, true);
                }
                WhiteTexture.bind(mc);
                renderNodes(mc.theWorld, camX, camY, camZ, partialTicks, WakeRenderPass.REGULAR, shaderWaterRendered);
            } finally {
                if (overlayScope != null) overlayScope.close();
            }
            return shaderWaterRendered;
        } finally {
            mc.entityRenderer.disableLightmap((double) partialTicks);
            GL11.glDepthMask(true);
            GL11.glPopAttrib();
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
        }
    }

    private void cullNodes(World world, double camX, double camY, double camZ) {
        ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
            .fastIterator();
        while (iterator.hasNext()) {
            WakeNode node = iterator.next()
                .getValue();
            double dx = node.x + 0.5D - camX;
            double dy = node.surfaceY - camY;
            double dz = node.z + 0.5D - camZ;
            double distanceSq = dx * dx + dy * dy + dz * dz;
            node.visible = node.world == world && distanceSq <= RENDER_DISTANCE_SQ
                && EffectView
                    .isVisible(node.x, node.surfaceY - 0.25D, node.z, node.x + 1, node.surfaceY + 0.25D, node.z + 1);
            node.detailStep = distanceSq <= FULL_DETAIL_DISTANCE_SQ ? 1 : distanceSq <= HALF_DETAIL_DISTANCE_SQ ? 2 : 4;
        }
    }

    /** Rewrites a visible node's foam tile once per tick, when its simulation has moved on. */
    private void updateFoamTiles(Minecraft mc) {
        WakeFoamTexture.bind(mc);
        if (ExperimentalWaterWakes.isActive()) return;
        ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
            .fastIterator();
        while (iterator.hasNext()) {
            WakeNode node = iterator.next()
                .getValue();
            if (!node.visible || !node.water || node.foamTick == tick) continue;
            bake(node);
            node.foamShown = WakeFoamTexture
                .writeTile(node.foamSlot, node.x, node.z, node.bakedCurrent, RENDER_GRID, RENDER_VERTEX_STRIDE);
            node.foamTick = tick;
        }
    }

    private void renderNodes(World world, double camX, double camY, double camZ, float partialTicks,
        WakeRenderPass pass, boolean shaderWaterRendered) {
        boolean experimental = ExperimentalWaterWakes.isActive();
        WakeRenderBatch batch = new WakeRenderBatch(Tessellator.instance, pass);
        try {
            ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
                .fastIterator();
            while (iterator.hasNext()) {
                WakeNode node = iterator.next()
                    .getValue();
                if (!node.visible || experimental && node.water) continue;
                boolean water = shaderWaterRendered && node.water;
                if (pass == WakeRenderPass.REGULAR ? water : !water) continue;
                if (pass == WakeRenderPass.FOAM && (node.foamTick != tick || !node.foamShown)) continue;
                if (pass != WakeRenderPass.REGULAR) {
                    batch.setBrightness(node.brightness);
                    batch.waterTint = node.waterTint;
                }
                if (pass == WakeRenderPass.FOAM) {
                    batch.addFoamNode(
                        node.x - camX,
                        node.surfaceY + SURFACE_OFFSET + 0.001D - camY,
                        node.z - camZ,
                        node.foamSlot);
                } else {
                    renderNode(batch, node, camX, camY, camZ, partialTicks);
                }
            }
        } finally {
            batch.finish();
        }
    }

    private void tickNodes(World world) {
        floodNodes.clear();
        ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
            .fastIterator();
        while (iterator.hasNext()) {
            WakeNode node = iterator.next()
                .getValue();
            if (node.world != world || !isValidNodePos(world, node.x, node.y, node.z)) {
                iterator.remove();
                releaseNode(node);
                continue;
            }

            node.prevAge = node.age;
            node.age++;
            if (node.age >= MAX_AGE) {
                iterator.remove();
                releaseNode(node);
                continue;
            }

            node.refreshLookups();
            node.prepareTick();
        }

        // Stage every node before reading neighbor history. Updating tiles one at a time made
        // a border read either this tick or last tick depending on hash-map iteration order.
        iterator = nodes.long2ObjectEntrySet()
            .fastIterator();
        while (iterator.hasNext()) {
            WakeNode node = iterator.next()
                .getValue();
            node.tick(
                nodes.get(nodeKey(node.x, node.y, node.z - 1)),
                nodes.get(nodeKey(node.x, node.y, node.z + 1)),
                nodes.get(nodeKey(node.x + 1, node.y, node.z)),
                nodes.get(nodeKey(node.x - 1, node.y, node.z)),
                nodes.get(nodeKey(node.x - 1, node.y, node.z - 1)),
                nodes.get(nodeKey(node.x + 1, node.y, node.z - 1)),
                nodes.get(nodeKey(node.x - 1, node.y, node.z + 1)),
                nodes.get(nodeKey(node.x + 1, node.y, node.z + 1)));

            if (node.floodLevel > 0 && node.age > FLOOD_FILL_TICK_DELAY) {
                floodNodes.add(node);
            }
        }

        for (int i = 0; i < floodNodes.size(); i++) {
            floodFill(floodNodes.get(i));
        }
    }

    private void spawnEntityWakes(Minecraft mc) {
        Entity viewer = mc.renderViewEntity;
        Entity player = mc.thePlayer;
        Entity vehicle = player == null ? null : player.ridingEntity;
        int count = 0;
        for (Object entry : mc.theWorld.loadedEntityList) {
            if (!(entry instanceof Entity)) {
                continue;
            }

            Entity entity = (Entity) entry;
            if (!shouldTrack(entity)) {
                // Riding interrupts the trail. Dismounting must start fresh at the new position,
                // without joining it to the last swimming position before boarding.
                trackers.remove(entity);
                continue;
            }

            if (entity == player || entity == vehicle) {
                updateEntityWake(mc.theWorld, entity, true);
                continue;
            }
            if (viewer == null) {
                continue;
            }

            // Fish, squid and dropped items in a busy sea once made most of the wake work. Keep the nearest few.
            double distanceSq = entity.getDistanceSqToEntity(viewer);
            if (distanceSq > SOURCE_RANGE_SQ) {
                continue;
            }
            if (count < MAX_SOURCES) {
                sources[count] = entity;
                sourceDistances[count++] = distanceSq;
                continue;
            }
            int farthest = 0;
            for (int i = 1; i < MAX_SOURCES; i++) {
                if (sourceDistances[i] > sourceDistances[farthest]) farthest = i;
            }
            if (distanceSq < sourceDistances[farthest]) {
                sources[farthest] = entity;
                sourceDistances[farthest] = distanceSq;
            }
        }

        for (int i = 0; i < count; i++) {
            updateEntityWake(mc.theWorld, sources[i], false);
            sources[i] = null;
        }
    }

    private void updateEntityWake(World world, Entity entity, boolean priority) {
        priorityInput = priority;
        try {
            updateEntityWake(world, entity);
        } finally {
            priorityInput = false;
        }
    }

    private void updateEntityWake(World world, Entity entity) {
        double surfaceY = getSurfaceY(world, entity);
        if (ExperimentalWaterWakes.isActive() && surfaceY >= 0
            && WetnessFluidHelper.getInteractableFluid(
                world,
                MathHelper.floor_double(entity.posX),
                MathHelper.floor_double(surfaceY),
                MathHelper.floor_double(entity.posZ)) == FluidRegistry.WATER) {
            trackers.remove(entity);
            return;
        }
        Tracker tracker = trackers.get(entity);
        if (tracker == null) {
            tracker = new Tracker();
            trackers.put(entity, tracker);
        }
        // An entity left out of the source budget for a while starts afresh instead of joining its old position.
        if (tracker.lastTick != tick - 1) {
            tracker.onSurface = false;
        }
        tracker.lastTick = tick;

        if (surfaceY < 0.0D || !isEntityOnSurface(entity, surfaceY)) {
            tracker.onSurface = false;
            tracker.swimBob.reset();
            tracker.prevX = entity.posX;
            tracker.prevY = entity.posY;
            tracker.prevZ = entity.posZ;
            return;
        }

        double dx = entity.posX - tracker.prevX;
        double dy = entity.posY - tracker.prevY;
        double dz = entity.posZ - tracker.prevZ;
        double distanceSq = dx * dx + dz * dz;
        if (!tracker.onSurface || distanceSq + dy * dy > TELEPORT_DISTANCE_SQ) {
            tracker.onSurface = true;
            tracker.swimBob.reset();
            tracker.prevX = entity.posX;
            tracker.prevY = entity.posY;
            tracker.prevZ = entity.posZ;
            return;
        }

        double distance = Math.sqrt(distanceSq);
        if (EtFuturumBoatCompat.isBoat(entity)) {
            spawnRowingTrails(world, entity, surfaceY, distance);
        }

        boolean swimming = entity instanceof EntityLivingBase && !entity.onGround && entity.boundingBox.minY < surfaceY;
        // Horizontal motion creates a trail; swimming strokes add independent outgoing ripples.
        if (distance >= MIN_TRAIL_DISTANCE) {
            spawnTrail(world, entity, tracker.prevX, tracker.prevZ, entity.posX, entity.posZ, surfaceY);
        }

        double bobVelocity = 0.0D;
        if (swimming) {
            bobVelocity = tracker.swimBob.update(dy);
        } else {
            tracker.swimBob.reset();
        }
        if (bobVelocity != 0.0D) {
            spawnSwimBobWake(world, entity, surfaceY, bobVelocity);
        }

        tracker.onSurface = true;
        tracker.prevX = entity.posX;
        tracker.prevY = entity.posY;
        tracker.prevZ = entity.posZ;
    }

    private static boolean shouldTrack(Entity entity) {
        if (entity.isDead || entity.ridingEntity != null || entity.worldObj == null || !entity.worldObj.isRemote) {
            return false;
        }

        return ThaumicHorizonsBoatCompat.isBoat(entity) || entity instanceof EntityBoat
            || entity instanceof EntityLivingBase
            || entity instanceof EntityItem
            || EtFuturumBoatCompat.isBoat(entity);
    }

    private void spawnRowingTrails(World world, Entity entity, double surfaceY, double velocity) {
        rowingTrailWorld = world;
        rowingTrailY = MathHelper.floor_double(surfaceY - 1.0E-4D);
        rowingTrailVelocity = velocity;
        EtFuturumBoatCompat.forEachRowingTrail(entity, velocity, rowingTrailConsumer);
        rowingTrailWorld = null;
    }

    private void spawnTrail(World world, Entity entity, double fromX, double fromZ, double toX, double toZ,
        double surfaceY) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        double distance = Math.sqrt(dx * dx + dz * dz);
        float density = Math.max(0.0F, Config.waterWakeDensity);
        if (distance < MIN_TRAIL_DISTANCE || density <= 0.0F) {
            return;
        }

        int y = MathHelper.floor_double(surfaceY - 1.0E-4D);
        float strength = INITIAL_STRENGTH * density;
        thickNodeTrail(world, fromX, fromZ, toX, toZ, y, strength, distance, entity.width);
    }

    private void spawnSwimBobWake(World world, Entity entity, double surfaceY, double bobVelocity) {
        float density = Math.max(0.0F, Config.waterWakeDensity);
        if (density <= 0.0F) {
            return;
        }

        double velocity = Math.max(MIN_SWIM_BOB_WAKE_VELOCITY, Math.min(0.4D, bobVelocity * 6.0D));
        int centerX = MathHelper.floor_double(entity.posX * NODE_RES);
        int centerZ = MathHelper.floor_double(entity.posZ * NODE_RES);
        int bodyRadius = Math.max(1, MathHelper.ceiling_float_int(entity.width * NODE_RES * 0.5F));
        int sourceRadius = Math.max(1, MathHelper.ceiling_float_int(bodyRadius * SWIM_BOB_WAKE_SOURCE_SCALE));
        int sourceRadiusSq = sourceRadius * sourceRadius;
        int y = MathHelper.floor_double(surfaceY - 1.0E-4D);
        float strength = SWIM_BOB_WAKE_STRENGTH * density;

        for (int dx = -sourceRadius; dx <= sourceRadius; dx++) {
            for (int dz = -sourceRadius; dz <= sourceRadius; dz++) {
                int distanceSq = dx * dx + dz * dz;
                if (distanceSq <= sourceRadiusSq) {
                    double radialDistance = Math.sqrt(distanceSq);
                    double radialFade = 1.0D - radialDistance / (sourceRadius + 0.5D);
                    stampPixel(
                        world,
                        centerX + dx,
                        centerZ + dz,
                        y,
                        strength,
                        velocity * Math.max(0.0D, radialFade),
                        inputStamp);
                }
            }
        }
    }

    private void nodeTrail(World world, double fromX, double fromZ, double toX, double toZ, int y, float waveStrength,
        double velocity) {
        int x1 = MathHelper.floor_double(fromX * NODE_RES);
        int z1 = MathHelper.floor_double(fromZ * NODE_RES);
        int x2 = MathHelper.floor_double(toX * NODE_RES);
        int z2 = MathHelper.floor_double(toZ * NODE_RES);
        stampLine(world, x1, z1, x2, z2, y, waveStrength, velocity, inputStamp);
    }

    private void thickNodeTrail(World world, double fromX, double fromZ, double toX, double toZ, int y,
        float waveStrength, double velocity, float width) {
        int x1 = MathHelper.floor_double(fromX * NODE_RES);
        int z1 = MathHelper.floor_double(fromZ * NODE_RES);
        int x2 = MathHelper.floor_double(toX * NODE_RES);
        int z2 = MathHelper.floor_double(toZ * NODE_RES);
        int w = Math.max(1, (int) (0.8F * width * NODE_RES / 2.0F));

        float len = (float) Math.sqrt((double) ((z1 - z2) * (z1 - z2) + (x2 - x1) * (x2 - x1)));
        if (len <= 0.0F) {
            return;
        }

        float nx = (z1 - z2) / len;
        float nz = (x2 - x1) / len;
        for (int i = -w; i < w; i++) {
            stampLine(
                world,
                MathHelper.floor_float(x1 + nx * i),
                MathHelper.floor_float(z1 + nz * i),
                MathHelper.floor_float(x2 + nx * i),
                MathHelper.floor_float(z2 + nz * i),
                y,
                waveStrength,
                velocity,
                inputStamp);
        }
    }

    private void floodFill(WakeNode node) {
        insertFloodNode(node, node.x, node.y, node.z - 1);
        insertFloodNode(node, node.x + 1, node.y, node.z);
        insertFloodNode(node, node.x, node.y, node.z + 1);
        insertFloodNode(node, node.x - 1, node.y, node.z);
        node.floodLevel = 0;
    }

    private void insertFloodNode(WakeNode source, int x, int y, int z) {
        int nextLevel = source.floodLevel - 1;
        if (nextLevel < 0) {
            return;
        }

        WakeNode node = getOrCreateNode(source.world, x, y, z, nextLevel);
        if (node != null) {
            node.age = 0;
            node.floodLevel = Math.max(node.floodLevel, nextLevel);
        }
    }

    private void trimNodeCap() {
        while (nodes.size() > MAX_NODES) {
            removeOldestNode();
        }
    }

    private void removeOldestNode() {
        long oldestKey = 0L;
        int oldestAge = -1;
        boolean found = false;
        WakeNode oldestNode = null;
        ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
            .fastIterator();
        while (iterator.hasNext()) {
            Long2ObjectMap.Entry<WakeNode> entry = iterator.next();
            WakeNode node = entry.getValue();
            if (node.age > oldestAge) {
                oldestAge = node.age;
                oldestKey = entry.getLongKey();
                oldestNode = node;
                found = true;
            }
        }

        if (found) {
            nodes.remove(oldestKey);
            releaseNode(oldestNode);
        }
    }

    private static double getSurfaceY(World world, Entity entity) {
        AxisAlignedBB box = entity.boundingBox;
        int minX = MathHelper.floor_double(box.minX - 0.001D);
        int maxX = MathHelper.floor_double(box.maxX + 0.001D);
        int minY = MathHelper.floor_double(box.minY - 0.75D);
        int maxY = MathHelper.floor_double(box.maxY + 0.35D);
        int minZ = MathHelper.floor_double(box.minZ - 0.001D);
        int maxZ = MathHelper.floor_double(box.maxZ + 0.001D);
        double best = -1.0D;

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!isWakeSurface(world, x, y, z)) {
                        continue;
                    }

                    double surface = getWakeSurfaceY(world, x, y, z);
                    if (surface > best) {
                        best = surface;
                    }
                }
            }
        }

        return best;
    }

    private static boolean isEntityOnSurface(Entity entity, double surfaceY) {
        AxisAlignedBB box = entity.boundingBox;
        return box.maxY > surfaceY + 0.01D && box.minY < surfaceY + 0.45D;
    }

    private static boolean isWakeSurface(World world, int x, int y, int z) {
        if (getWakeSurfaceY(world, x, y, z) < 0.0D) {
            return false;
        }

        return WetnessFluidHelper.getInteractableFluid(world, x, y + 1, z) == null;
    }

    private static boolean isValidNodePos(World world, int x, int y, int z) {
        if (!isWakeSurface(world, x, y, z)) {
            return false;
        }

        Fluid fluid = WetnessFluidHelper.getInteractableFluid(world, x, y, z);
        if (fluid == FluidRegistry.WATER && world.getBlock(x, y, z) instanceof BlockLiquid) {
            return world.getBlockMetadata(x, y, z) == 0;
        }

        return WetnessFluidHelper.getWettableFluidHeight(world, x, y, z) >= 0.999F;
    }

    private static double getWakeSurfaceY(World world, int x, int y, int z) {
        return WetnessFluidHelper.getWettableFluidSurfaceY(world, x, y, z);
    }

    private static float[] sampleWakeFluidColor(World world, int x, int y, int z) {
        return WetnessFluidHelper.getWettableFluidColor(world, x, y, z);
    }

    private void renderNode(WakeRenderBatch batch, WakeNode node, double camX, double camY, double camZ,
        float partialTicks) {
        float ageDelta = node.prevAge + (node.age - node.prevAge) * partialTicks;
        float progress = clamp(ageDelta / (float) MAX_AGE, 0.0F, 1.0F);
        float ageFade = 1.0F - progress * progress;
        if (ageFade <= 0.003F) {
            return;
        }
        if (batch.pass != WakeRenderPass.REGULAR) {
            renderSmoothNode(batch, node, camX, camY, camZ, partialTicks);
            return;
        }

        node.updateBands(tick);
        for (int band = 0; band < BAND_COUNT; band++) {
            int[] color = WAKE_COLORS[band];
            float opacity = color[3] == 0xFF ? ageFade : ageFade * Config.waterWakeAlpha;
            bandAlphas[band] = (int) (color[3] * opacity);
        }

        double pixelSize = 1.0D / NODE_RES;
        double y = node.surfaceY + SURFACE_OFFSET - camY;
        for (int pixelZ = 0; pixelZ < NODE_RES; pixelZ++) {
            double z0 = node.z + pixelZ * pixelSize - camZ;
            double z1 = z0 + pixelSize;
            int row = pixelZ * NODE_RES;
            int pixelX = 0;
            while (pixelX < NODE_RES) {
                // A run of equally banded pixels is one flat quad of one color.
                int band = node.bands[row + pixelX];
                int end = pixelX + 1;
                while (end < NODE_RES && node.bands[row + end] == band) {
                    end++;
                }
                int alpha = bandAlphas[band];
                if (alpha > 2) {
                    int rgb = node.bandColors[band];
                    batch.addQuad(
                        node.x + pixelX * pixelSize - camX,
                        node.x + end * pixelSize - camX,
                        y,
                        z0,
                        z1,
                        rgb >> 16 & 0xFF,
                        rgb >> 8 & 0xFF,
                        rgb & 0xFF,
                        alpha);
                }
                pixelX = end;
            }
        }
    }

    private void renderSmoothNode(WakeRenderBatch batch, WakeNode node, double camX, double camY, double camZ,
        float partialTicks) {
        bake(node);
        int step = node.detailStep;
        int cells = NODE_RES / step;
        int grid = cells + 1;
        float[] previous = node.bakedPrevious;
        float[] current = node.bakedCurrent;
        // Blend last tick's and this tick's vertices once, at the detail this distance needs.
        for (int z = 0; z < grid; z++) {
            for (int x = 0; x < grid; x++) {
                int from = (z * step * RENDER_GRID + x * step) * RENDER_VERTEX_STRIDE;
                int to = (z * grid + x) * FRAME_VERTEX_STRIDE;
                frameVertices[to] = lerp(previous[from], current[from], partialTicks);
                frameVertices[to + 1] = lerp(previous[from + 1], current[from + 1], partialTicks);
                frameVertices[to + 2] = lerp(previous[from + 2], current[from + 2], partialTicks);
                frameVertices[to + 3] = lerp(previous[from + 4], current[from + 4], partialTicks);
            }
        }
        double y = node.surfaceY + SURFACE_OFFSET - camY;
        double cellSize = step / (double) NODE_RES;
        for (int z = 0; z < cells; z++) {
            for (int x = 0; x < cells; x++) {
                int a = (z * grid + x) * FRAME_VERTEX_STRIDE;
                int b = a + grid * FRAME_VERTEX_STRIDE;
                int c = b + FRAME_VERTEX_STRIDE;
                int d = a + FRAME_VERTEX_STRIDE;
                float activity = step == 1
                    ? Math.max(
                        Math.max(frameVertices[a + 3], frameVertices[b + 3]),
                        Math.max(frameVertices[c + 3], frameVertices[d + 3]))
                    : coarseActivity(previous, current, partialTicks, x * step, z * step, step);
                if (activity <= 0.35F) continue;
                double x0 = node.x + x * cellSize - camX;
                double z0 = node.z + z * cellSize - camZ;
                batch.addSmoothQuad(
                    x0,
                    x0 + cellSize,
                    y,
                    z0,
                    z0 + cellSize,
                    x * step,
                    z * step,
                    step,
                    frameVertices,
                    a,
                    b,
                    c,
                    d);
            }
        }
    }

    /** The strongest activity under a coarse quad, so a ripple inside it still draws the quad. */
    private static float coarseActivity(float[] previous, float[] current, float partialTicks, int startX, int startZ,
        int step) {
        float activity = 0.0F;
        for (int z = startZ; z <= startZ + step; z++) {
            for (int x = startX; x <= startX + step; x++) {
                int index = (z * RENDER_GRID + x) * RENDER_VERTEX_STRIDE + 4;
                activity = Math.max(activity, lerp(previous[index], current[index], partialTicks));
            }
        }
        return activity;
    }

    /**
     * Computes a node's shader-water vertices once per tick. Frames blend the last two, as the waves they come from
     * only change on ticks.
     */
    private void bake(WakeNode node) {
        if (node.bakedTick == tick) return;
        boolean continuous = node.bakedTick == tick - 1;
        float[] spare = node.bakedPrevious;
        node.bakedPrevious = node.bakedCurrent;
        node.bakedCurrent = spare;
        computeVertices(node, node.bakedCurrent);
        if (!continuous) System.arraycopy(node.bakedCurrent, 0, node.bakedPrevious, 0, node.bakedCurrent.length);
        node.bakedTick = tick;
    }

    private void computeVertices(WakeNode node, float[] vertices) {
        for (int z = -1; z <= NODE_RES; z++) {
            for (int x = -1; x <= NODE_RES; x++) {
                WakeNode source = node;
                int sx = x, sz = z;
                if (x < 0 || x >= NODE_RES || z < 0 || z >= NODE_RES) {
                    source = nodes.get(nodeKey(node.x + (x >> NODE_POWER), node.y, node.z + (z >> NODE_POWER)));
                    if (source == null || source.world != node.world) {
                        source = node;
                        // Missing simulation coverage is not a sudden drop in water height.
                        sx = MathHelper.clamp_int(x, 0, NODE_RES - 1);
                        sz = MathHelper.clamp_int(z, 0, NODE_RES - 1);
                    }
                }
                int sample = (z + 1) * NODE_GRID + x + 1;
                renderSamples[sample] = source.getWave(sx & NODE_MASK, sz & NODE_MASK);
                float progress = clamp(source.age / (float) MAX_AGE, 0.0F, 1.0F);
                renderFades[sample] = 1.0F - progress * progress;
            }
        }
        boolean west = nodes.containsKey(nodeKey(node.x - 1, node.y, node.z));
        boolean east = nodes.containsKey(nodeKey(node.x + 1, node.y, node.z));
        boolean north = nodes.containsKey(nodeKey(node.x, node.y, node.z - 1));
        boolean south = nodes.containsKey(nodeKey(node.x, node.y, node.z + 1));
        for (int z = 0; z < RENDER_GRID; z++) {
            for (int x = 0; x < RENDER_GRID; x++) {
                int sample = z * NODE_GRID + x;
                float a = renderSamples[sample];
                float b = renderSamples[sample + 1];
                float c = renderSamples[sample + NODE_GRID];
                float d = renderSamples[sample + NODE_GRID + 1];
                float fade = (renderFades[sample] + renderFades[sample + 1]
                    + renderFades[sample + NODE_GRID]
                    + renderFades[sample + NODE_GRID + 1]) * 0.25F;
                float coverage = (west ? 1.0F : edgeFade(x)) * (east ? 1.0F : edgeFade(NODE_RES - x))
                    * (north ? 1.0F : edgeFade(z))
                    * (south ? 1.0F : edgeFade(NODE_RES - z));
                float activity = Math.max(Math.max(Math.abs(a), Math.abs(b)), Math.max(Math.abs(c), Math.abs(d)));
                float strength = SHADER_WAKE_NORMAL_SCALE * activity
                    / (activity + 2.0F)
                    * Config.waterWakeAlpha
                    * fade
                    * coverage;
                float nx = (a + c - b - d) * strength;
                float nz = (a + b - c - d) * strength;
                // These normals perturb a flat surface, not displaced wave geometry. Steep normals
                // can send the pack's reflection rays below the water into its opaque terrain buffer,
                // making the wake look like a hole. Bound the total slope smoothly in every direction.
                float slopeScale = SHADER_WAKE_MAX_SLOPE
                    / (float) Math.sqrt(SHADER_WAKE_MAX_SLOPE * SHADER_WAKE_MAX_SLOPE + nx * nx + nz * nz);
                nx *= slopeScale;
                nz *= slopeScale;
                float inverseLength = 1.0F / (float) Math.sqrt(nx * nx + 1.0F + nz * nz);
                int vertex = (z * RENDER_GRID + x) * RENDER_VERTEX_STRIDE;
                vertices[vertex] = nx * inverseLength;
                vertices[vertex + 1] = inverseLength;
                vertices[vertex + 2] = nz * inverseLength;
                // Match the stock wake's white band, not every steep or high part of the water.
                // Apply each sample's age before averaging so foam also joins across tile boundaries.
                vertices[vertex
                    + 3] = (sampleFoamDensity(a) * renderFades[sample] + sampleFoamDensity(b) * renderFades[sample + 1]
                        + sampleFoamDensity(c) * renderFades[sample + NODE_GRID]
                        + sampleFoamDensity(d) * renderFades[sample + NODE_GRID + 1]) * 0.25F * coverage;
                vertices[vertex + 4] = activity * fade;
            }
        }
    }

    private static float edgeFade(int distance) {
        float t = clamp(distance * 0.5F, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float sampleFoamDensity(float wave) {
        // The stock color table is white between sigmoid values 0.6 and 0.7, or heights
        // 4.05 and 8.47. Soften those edges while keeping the higher blue band as water.
        float enter = clamp((wave - 2.8F) / 2.5F, 0.0F, 1.0F);
        float leave = clamp((9.72F - wave) / 2.5F, 0.0F, 1.0F);
        return SHADER_FOAM_DENSITY * enter * enter * (3.0F - 2.0F * enter) * leave * leave * (3.0F - 2.0F * leave);
    }

    private static double[] makeWaveBands() {
        double[] bands = new double[COLOR_INTERVALS.length];
        for (int i = 0; i < bands.length; i++) {
            bands[i] = -10.0D * Math.log(1.0D / COLOR_INTERVALS[i] - 1.0D);
        }
        return bands;
    }

    private static int bandOf(float wave) {
        for (int i = 0; i < WAVE_BANDS.length; i++) {
            if (wave < WAVE_BANDS[i]) {
                return i;
            }
        }
        return WAVE_BANDS.length;
    }

    private static int bandColor(int band, float tintR, float tintG, float tintB) {
        int[] color = WAKE_COLORS[band];
        double srcA = Math.pow(color[3] / 255.0D, 5.0D);
        int r = (int) (color[0] * srcA + tintR * 255.0F * (1.0D - srcA));
        int g = (int) (color[1] * srcA + tintG * 255.0F * (1.0D - srcA));
        int b = (int) (color[2] * srcA + tintB * 255.0F * (1.0D - srcA));
        return r << 16 | g << 8 | b;
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    private void stampLine(World world, int x1, int z1, int x2, int z2, int y, float waveStrength, double velocity,
        int stamp) {
        int dz = z2 - z1;
        int dx = x2 - x1;
        if (dx == 0) {
            if (z2 < z1) {
                int temp = z1;
                z1 = z2;
                z2 = temp;
            }
            for (int z = z1; z < z2 + 1; z++) {
                stampPixel(world, x1, z, y, waveStrength, velocity, stamp);
            }
        } else {
            float k = (float) dz / dx;
            int adjust = k >= 0 ? 1 : -1;
            int offset = 0;
            if (k <= 1 && k >= -1) {
                int delta = Math.abs(dz) * 2;
                int threshold = Math.abs(dx);
                int thresholdInc = Math.abs(dx) * 2;
                int z = z1;
                if (x2 < x1) {
                    int temp = x1;
                    x1 = x2;
                    x2 = temp;
                    z = z2;
                }
                for (int x = x1; x < x2 + 1; x++) {
                    stampPixel(world, x, z, y, waveStrength, velocity, stamp);
                    offset += delta;
                    if (offset >= threshold) {
                        z += adjust;
                        threshold += thresholdInc;
                    }
                }
            } else {
                int delta = Math.abs(dx) * 2;
                int threshold = Math.abs(dz);
                int thresholdInc = Math.abs(dz) * 2;
                int x = x1;
                if (z2 < z1) {
                    int temp = z1;
                    z1 = z2;
                    z2 = temp;
                }
                for (int z = z1; z < z2 + 1; z++) {
                    stampPixel(world, x, z, y, waveStrength, velocity, stamp);
                    offset += delta;
                    if (offset >= threshold) {
                        x += adjust;
                        threshold += thresholdInc;
                    }
                }
            }
        }
    }

    private void stampPixel(World world, int pixelX, int pixelZ, int y, float waveStrength, double velocity,
        int stamp) {
        WakeNode node = getOrCreateNode(world, pixelX >> NODE_POWER, y, pixelZ >> NODE_POWER, FLOOD_FILL_DISTANCE);
        if (node == null) {
            return;
        }

        node.beginInputStamp(stamp);
        node.setInitialValue(pixelX & NODE_MASK, pixelZ & NODE_MASK, waveStrength, velocity);
    }

    private WakeNode getOrCreateNode(World world, int x, int y, int z, int floodLevel) {
        long key = nodeKey(x, y, z);
        WakeNode node = nodes.get(key);
        if (node != null) {
            node.floodLevel = Math.max(node.floodLevel, floodLevel);
            return node;
        }

        // When full, only the local player's own wake pushes out the oldest nodes. Everything else waits for room.
        boolean full = nodes.size() >= MAX_NODES;
        if (full && !priorityInput) {
            return null;
        }

        if (!isValidNodePos(world, x, y, z)) {
            return null;
        }

        if (full) {
            removeOldestNode();
        }

        node = acquireNode(world, x, y, z, floodLevel);
        nodes.put(key, node);
        return node;
    }

    private WakeNode acquireNode(World world, int x, int y, int z, int floodLevel) {
        WakeNode node = nodePool.pollFirst();
        if (node == null) {
            node = new WakeNode();
        }
        node.reset(world, x, y, z, floodLevel);
        node.foamSlot = freeFoamSlotCount > 0 ? freeFoamSlots[--freeFoamSlotCount] : -1;
        return node;
    }

    private void releaseNode(WakeNode node) {
        if (node == null) {
            return;
        }
        if (node.foamSlot >= 0) {
            freeFoamSlots[freeFoamSlotCount++] = node.foamSlot;
            node.foamSlot = -1;
        }
        if (nodePool.size() >= MAX_NODES) {
            return;
        }

        node.release();
        nodePool.addLast(node);
    }

    private void clearNodes() {
        ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
            .fastIterator();
        while (iterator.hasNext()) {
            releaseNode(
                iterator.next()
                    .getValue());
        }
        nodes.clear();
        floodNodes.clear();
    }

    private int nextStampId() {
        stampId++;
        if (stampId == 0) {
            ObjectIterator<Long2ObjectMap.Entry<WakeNode>> iterator = nodes.long2ObjectEntrySet()
                .fastIterator();
            while (iterator.hasNext()) {
                iterator.next()
                    .getValue().inputStamp = 0;
            }
            stampId = 1;
        }
        return stampId;
    }

    private static long nodeKey(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (long) y & 0xFFFL;
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private static class Tracker {

        double prevX;
        double prevY;
        double prevZ;
        boolean onSurface;
        int lastTick = UNBAKED;
        final SwimBobTracker swimBob = new SwimBobTracker();
    }

    private static class WakeRenderBatch {

        private final Tessellator tessellator;
        private final WakeRenderPass pass;
        private final IIcon waterIcon;
        private int brightness = FULL_BRIGHT;
        private int waterTint = 0xFFFFFF;
        private int quads;

        WakeRenderBatch(Tessellator tessellator, WakeRenderPass pass) {
            this.tessellator = tessellator;
            this.pass = pass;
            waterIcon = pass == WakeRenderPass.WATER ? Blocks.water.getIcon(1, 0) : null;
            begin();
        }

        void setBrightness(int brightness) {
            this.brightness = brightness;
            tessellator.setBrightness(brightness);
        }

        void addSmoothQuad(double x0, double x1, double y, double z0, double z1, int pixelX, int pixelZ, int pixels,
            float[] vertices, int a, int b, int c, int d) {
            if (quads >= MAX_WAKE_RENDER_BATCH_QUADS) flush();
            double u0 = waterIcon.getInterpolatedU(pixelX);
            double u1 = waterIcon.getInterpolatedU(pixelX + pixels);
            double v0 = waterIcon.getInterpolatedV(pixelZ);
            double v1 = waterIcon.getInterpolatedV(pixelZ + pixels);
            smoothVertex(x0, y, z0, u0, v0, vertices, a);
            smoothVertex(x0, y, z1, u0, v1, vertices, b);
            smoothVertex(x1, y, z1, u1, v1, vertices, c);
            smoothVertex(x1, y, z0, u1, v0, vertices, d);
            quads++;
        }

        private void smoothVertex(double x, double y, double z, double u, double v, float[] vertices, int index) {
            tessellator.setNormal(vertices[index], vertices[index + 1], vertices[index + 2]);
            tessellator.setColorOpaque_I(waterTint);
            tessellator.addVertexWithUV(x, y, z, u, v);
        }

        void addFoamNode(double x, double y, double z, int tile) {
            if (quads >= MAX_WAKE_RENDER_BATCH_QUADS) flush();
            double u0 = WakeFoamTexture.u0(tile);
            double v0 = WakeFoamTexture.v0(tile);
            double u1 = WakeFoamTexture.u1(tile);
            double v1 = WakeFoamTexture.v1(tile);
            tessellator.setNormal(0.0F, 1.0F, 0.0F);
            tessellator.setColorRGBA(255, 255, 255, 255);
            tessellator.addVertexWithUV(x, y, z, u0, v0);
            tessellator.addVertexWithUV(x, y, z + 1.0D, u0, v1);
            tessellator.addVertexWithUV(x + 1.0D, y, z + 1.0D, u1, v1);
            tessellator.addVertexWithUV(x + 1.0D, y, z, u1, v0);
            quads++;
        }

        void addQuad(double x0, double x1, double y, double z0, double z1, int red, int green, int blue, int alpha) {
            if (quads >= MAX_WAKE_RENDER_BATCH_QUADS) {
                flush();
            }

            tessellator.setNormal(0.0F, 1.0F, 0.0F);
            tessellator.setColorRGBA(red, green, blue, alpha);
            tessellator.addVertexWithUV(x0, y, z0, WhiteTexture.U, WhiteTexture.V);
            tessellator.addVertexWithUV(x0, y, z1, WhiteTexture.U, WhiteTexture.V);
            tessellator.addVertexWithUV(x1, y, z1, WhiteTexture.U, WhiteTexture.V);
            tessellator.addVertexWithUV(x1, y, z0, WhiteTexture.U, WhiteTexture.V);
            quads++;
        }

        void finish() {
            tessellator.draw();
        }

        private void flush() {
            tessellator.draw();
            quads = 0;
            begin();
        }

        private void begin() {
            tessellator.startDrawingQuads();
            tessellator.setBrightness(brightness);
        }
    }

    private static class WakeNode {

        final float[][] u = new float[][] { new float[NODE_CELLS], new float[NODE_CELLS], new float[NODE_CELLS] };
        final float[] initialValues = new float[NODE_CELLS];
        // Shader-water vertices of the last two ticks, and the regular wake's color band per pixel.
        float[] bakedPrevious = new float[RENDER_GRID * RENDER_GRID * RENDER_VERTEX_STRIDE];
        float[] bakedCurrent = new float[RENDER_GRID * RENDER_GRID * RENDER_VERTEX_STRIDE];
        final byte[] bands = new byte[NODE_RES * NODE_RES];
        final int[] bandColors = new int[BAND_COUNT];
        World world;
        int x;
        int y;
        int z;
        long key;
        double surfaceY;
        float tintR;
        float tintG;
        float tintB;
        int floodLevel;
        int age;
        int prevAge;
        int inputStamp;
        int bakedTick = UNBAKED;
        int bandTick = UNBAKED;
        int foamTick = UNBAKED;
        int foamSlot = -1;
        boolean foamShown;
        // Looked up once a tick, not by every pass of every frame.
        boolean water;
        int brightness;
        int waterTint;
        boolean visible;
        int detailStep = 1;

        void reset(World world, int x, int y, int z, int floodLevel) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.key = nodeKey(x, y, z);
            this.surfaceY = getWakeSurfaceY(world, x, y, z);
            float[] tint = sampleWakeFluidColor(world, x, y, z);
            this.tintR = tint[0];
            this.tintG = tint[1];
            this.tintB = tint[2];
            for (int band = 0; band < BAND_COUNT; band++) {
                bandColors[band] = bandColor(band, tintR, tintG, tintB);
            }
            this.waterTint = Blocks.water.colorMultiplier(world, x, y, z);
            refreshLookups();
            this.floodLevel = floodLevel;
            this.age = 0;
            this.prevAge = 0;
            this.inputStamp = 0;
            this.bakedTick = UNBAKED;
            this.bandTick = UNBAKED;
            this.foamTick = UNBAKED;
            this.foamShown = false;
            this.visible = false;
            clearAll();
        }

        void refreshLookups() {
            water = WetnessFluidHelper.getInteractableFluid(world, x, y, z) == FluidRegistry.WATER;
            brightness = world.getLightBrightnessForSkyBlocks(x, y + 1, z, 0);
        }

        void updateBands(int tick) {
            if (bandTick == tick) return;
            for (int z = 0; z < NODE_RES; z++) {
                for (int x = 0; x < NODE_RES; x++) {
                    bands[z * NODE_RES + x] = (byte) bandOf(getWave(x, z));
                }
            }
            bandTick = tick;
        }

        void release() {
            world = null;
            inputStamp = 0;
        }

        void beginInputStamp(int stamp) {
            if (inputStamp == stamp) {
                return;
            }

            inputStamp = stamp;
            age = 0;
            floodLevel = FLOOD_FILL_DISTANCE;
            clearInitialValues();
        }

        void setInitialValue(int x, int z, float waveStrength, double velocity) {
            float value = (float) (waveStrength * velocity) * (NODE_RES / 16.0F);
            for (int dz = -1; dz < 2; dz++) {
                for (int dx = -1; dx < 2; dx++) {
                    int px = x + dx + 1;
                    int pz = z + dz + 1;
                    int index = index(px, pz);
                    if (Math.abs(value) > Math.abs(initialValues[index])) {
                        initialValues[index] = value;
                    }
                }
            }
        }

        void clearAll() {
            for (int i = 0; i < u.length; i++) {
                Arrays.fill(u[i], 0.0F);
            }
            clearInitialValues();
        }

        void clearInitialValues() {
            Arrays.fill(initialValues, 0.0F);
        }

        void prepareTick() {
            float[] current = u[0];
            float[] previous = u[1];
            float[] older = u[2];
            for (int z = 1; z < NODE_RES + 1; z++) {
                for (int x = 1; x < NODE_RES + 1; x++) {
                    int index = index(x, z);
                    current[index] += initialValues[index];
                    initialValues[index] = 0.0F;
                    older[index] = previous[index];
                    previous[index] = current[index];
                }
            }
        }

        void tick(WakeNode north, WakeNode south, WakeNode east, WakeNode west, WakeNode northwest, WakeNode northeast,
            WakeNode southwest, WakeNode southeast) {
            float alpha = (float) Math.pow(WAVE_PROPAGATION_FACTOR * 16.0F / 20.0F, 2.0D);
            float beta = (float) (Math.log(10.0D * WAVE_DECAY_FACTOR + 10.0D) / Math.log(20.0D));
            float[] current = u[0];
            float[] previous = u[1];
            float[] older = u[2];
            for (int i = 1; i <= NODE_RES; i++) {
                previous[index(i, 0)] = neighborValue(north, i, NODE_RES);
                previous[index(i, NODE_RES + 1)] = neighborValue(south, i, 1);
                previous[index(0, i)] = neighborValue(west, NODE_RES, i);
                previous[index(NODE_RES + 1, i)] = neighborValue(east, 1, i);
            }
            previous[index(0, 0)] = neighborValue(northwest, NODE_RES, NODE_RES);
            previous[index(NODE_RES + 1, 0)] = neighborValue(northeast, 1, NODE_RES);
            previous[index(0, NODE_RES + 1)] = neighborValue(southwest, NODE_RES, 1);
            previous[index(NODE_RES + 1, NODE_RES + 1)] = neighborValue(southeast, 1, 1);

            for (int z = 1; z < NODE_RES + 1; z++) {
                for (int x = 1; x < NODE_RES + 1; x++) {
                    int index = index(x, z);
                    current[index] = (float) (alpha
                        * (0.5F * previous[index(x, z - 1)] + 0.25F * previous[index(x + 1, z - 1)]
                            + 0.5F * previous[index(x + 1, z)]
                            + 0.25F * previous[index(x + 1, z + 1)]
                            + 0.5F * previous[index(x, z + 1)]
                            + 0.25F * previous[index(x - 1, z + 1)]
                            + 0.5F * previous[index(x - 1, z)]
                            + 0.25F * previous[index(x - 1, z - 1)]
                            - 3.0F * previous[index])
                        + 2.0F * previous[index]
                        - older[index]);
                    current[index] *= beta;
                }
            }
        }

        private static float neighborValue(WakeNode node, int x, int z) {
            return node == null ? 0.0F : node.u[1][index(x, z)];
        }

        float getWave(int x, int z) {
            int index = index(x + 1, z + 1);
            return (u[0][index] + u[1][index] + u[2][index]) / 3.0F;
        }

        private static int index(int x, int z) {
            return z * NODE_GRID + x;
        }
    }
}
