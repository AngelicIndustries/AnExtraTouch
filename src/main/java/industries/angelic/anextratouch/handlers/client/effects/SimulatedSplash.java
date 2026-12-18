package industries.angelic.anextratouch.handlers.client.effects;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A sheet of water thrown outwards at impact, followed by the jet from the collapsing cavity. */
@SideOnly(Side.CLIENT)
final class SimulatedSplash {

    private static final float DURATION = 24;
    private static final float REBOUND = 5;
    private static final float CROWN_TICKS = 11;
    private static final int SPOKES_PER_FINGER = 8;
    private static final int DROPS_PER_FINGER = 8;
    private static final float DROP_RIPPLE_TICKS = 6;
    private static final float GRAVITY = 0.065F;

    private static final int MAX_FINGERS = 12;
    // Per finger: four quads per crown spoke including the bead, five per jet section,
    // one per wave segment, and one per drop (in flight or on the water).
    static final int MAX_QUADS = MAX_FINGERS
        * (4 * SPOKES_PER_FINGER + 5 * SPOKES_PER_FINGER / 4 + SPOKES_PER_FINGER / 2 + DROPS_PER_FINGER);
    // Forge grows and discards its vertex buffer past 131072 ints. Leave space for its growth check.
    static final int BATCH_SIZE = (4096 - 1) / MAX_QUADS;

    private static final int TILE = 64;
    private static ResourceLocation texture;

    final World world;
    final double x, y, z;
    private final float scale;
    private final float timeScale;
    private final float r, g, b;
    private final Spoke[] spokes;
    private final Drop[] drops;
    // Two adjacent cross sections suffice to draw the whole sheet.
    private final Section first = new Section(), second = new Section();
    private int age;
    private int brightness;
    boolean visible;
    private boolean shader;
    private int step;
    private float minDropSize;

    SimulatedSplash(World world, double x, double y, double z, float width, float speed, float[] rgb) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        scale = scale(width, speed);
        // Scaling time with the square root of distance keeps the drops under the same gravity.
        timeScale = (float) Math.sqrt(scale);
        r = rgb[0];
        g = rgb[1];
        b = rgb[2];
        refreshLight();

        // Pick the shape once. Each finger of the crown sheds a cluster of drops along its own heading.
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int fingers = random.nextInt(9, MAX_FINGERS + 1);
        spokes = new Spoke[fingers * SPOKES_PER_FINGER];
        drops = new Drop[fingers * DROPS_PER_FINGER];
        double start = random.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < fingers; i++) {
            float peak = 0.22F + random.nextFloat() * 0.78F;
            float spread = random.nextFloat();
            float tip = 2.5F + random.nextFloat() * 3;
            float slope = 0.52F + random.nextFloat() * 0.68F;
            for (int j = 0; j < SPOKES_PER_FINGER; j++) {
                int index = i * SPOKES_PER_FINGER + j;
                double angle = start + (index + random.nextFloat() * 0.4) * 2 * Math.PI / spokes.length;
                float offset = (j - tip) * slope;
                float ridge = peak / (1 + offset * offset);
                // Always keep the valley and the tip, even on the coarsest crown.
                int keep = j == 0 || j == Math.round(tip) ? 4 : j == 2 || j == 6 ? 2 : 1;
                spokes[index] = new Spoke(angle, ridge, 0.52F * spread + 0.48F * random.nextFloat(), keep);
            }
            Spoke direction = spokes[i * SPOKES_PER_FINGER + Math.round(tip)];
            for (int j = 0; j < DROPS_PER_FINGER; j++) {
                boolean jet = j == DROPS_PER_FINGER - 1;
                float outward = jet ? 0.008F + random.nextFloat() * 0.057F : 0.058F + random.nextFloat() * 0.080F;
                float lift = jet ? 0.23F + random.nextFloat() * 0.13F
                    : 0.17F + 0.15F * peak + random.nextFloat() * 0.1F;
                drops[i * DROPS_PER_FINGER + j] = new Drop(direction, outward, lift, jet, random);
            }
        }
    }

    // Top row: spray disc and shading ramp (some shader packs flatten vertex colours).
    // Bottom row: a drop's landing ring and the two slopes of the travelling wave.
    static void bind(Minecraft mc) {
        if (texture == null) {
            DynamicTexture atlas = new DynamicTexture(2 * TILE, 2 * TILE);
            int[] pixels = atlas.getTextureData();
            for (int y = 0; y < TILE; y++) {
                for (int x = 0; x < TILE; x++) {
                    int index = y * 2 * TILE + x;
                    float u = (2 * x + 1.0F) / TILE - 1;
                    float v = (2 * y + 1.0F) / TILE - 1;
                    float r2 = u * u + v * v;
                    float alpha = Math.max(0, Math.min(1, (0.9F - r2) * 1.65F));
                    pixels[index] = (int) (255 * alpha) << 24 | 0xFFFFFF;
                    int opacity = 255 * y / (TILE - 1);
                    int shade = 96 + 159 * x / (TILE - 1);
                    pixels[index + TILE] = opacity << 24 | shade * 0x010101;

                    index += 2 * TILE * TILE;
                    float radius = (float) Math.sqrt(r2);
                    float ring = peak(radius, 0.8F, 0.09F) + 0.32F * peak(radius, 0.61F, 0.11F);
                    pixels[index] = (int) (255 * ring) << 24 | 0xFFFFFF;
                    pixels[index + TILE] = wavePixel(u, (v + 1) * 0.5F);
                }
            }
            atlas.updateDynamicTexture();
            texture = mc.getTextureManager()
                .getDynamicTextureLocation("anextratouch/spray", atlas);
        }
        mc.getTextureManager()
            .bindTexture(texture);
    }

    private static float peak(float x, float centre, float width) {
        return Math.max(0, 1 - Math.abs(x - centre) / width);
    }

    // U selects the view angle. V runs from the inner slope to the outer slope.
    private static int wavePixel(float facing, float distance) {
        float inner = peak(distance, 0.35F, 0.35F);
        float outer = peak(distance, 0.78F, 0.22F);
        int shade = (int) (96 + 79 * (inner * (1 + facing) + outer * (1 - facing)));
        int opacity = (int) (255 * (0.47F * inner + 0.60F * outer + 0.1F * peak(distance, 0.6F, 0.13F)));
        return opacity << 24 | shade * 0x010101;
    }

    static float scale(float width, float speed) {
        float widthScale = Math.max(0.4F, Math.min(2.0F, width / 0.6F));
        return widthScale * (0.55F + 0.45F * Math.min(1.0F, speed / 0.8F));
    }

    private void refreshLight() {
        if (world == null) return;
        brightness = world.getLightBrightnessForSkyBlocks(
            MathHelper.floor_double(x),
            MathHelper.floor_double(y + 0.5),
            MathHelper.floor_double(z),
            0);
    }

    boolean tick() {
        age++;
        if (age % 4 == 0) refreshLight();
        return time(0) < DURATION;
    }

    // Entries are detected during the tick, before the manager advances age at END.
    float time(float partialTicks) {
        return Math.max(0, age - 1 + partialTicks) / timeScale;
    }

    // A shallow entry can put the camera right in the returning jet.
    float jetVisibility(double dx, double dy, double dz) {
        double above = Math.max(0, dy - 0.75 * scale);
        double distanceSq = dx * dx + above * above + dz * dz;
        return (float) Math.min(1, distanceSq / (0.36 * scale * scale));
    }

    boolean inView() {
        // Allow for the furthest spray, which travels beyond the ripple.
        double reach = 2.75 * scale;
        return EffectView.isVisible(x - reach, y - 0.2, z - reach, x + reach, y + 1.7 * scale, z + reach);
    }

    void render(Tessellator t, double camX, double camY, double camZ, float partialTicks, boolean shader) {
        this.shader = shader;
        float time = time(partialTicks);
        if (time <= 0 || time >= DURATION) return;
        double ox = x - camX, oy = y - camY, oz = z - camZ;
        t.setBrightness(brightness);
        t.setNormal(0, 1, 0);
        double eyeX = ActiveRenderInfo.objectX - ox, eyeZ = ActiveRenderInfo.objectZ - oz;
        double eyeY = ActiveRenderInfo.objectY - oy;
        double distance = Math.sqrt(eyeX * eyeX + eyeY * eyeY + eyeZ * eyeZ);
        float inverse = (float) (1 / Math.max(0.1, distance));
        float viewX = (float) eyeX * inverse, viewZ = (float) eyeZ * inverse;
        // Choose detail once so moving the camera past a threshold cannot pop the crown.
        if (step == 0) {
            step = detailStep(distance / scale);
            minDropSize = (float) distance * 0.001F;
        }
        ripple(t, ox, oy, oz, time, viewX, viewZ);
        if (time < CROWN_TICKS) {
            Section prev = first, next = second;
            prev.crown(spokes[0], time);
            for (int i = 1; i <= spokes.length; i++) {
                Spoke s = spokes[i == spokes.length ? 0 : i];
                if (s.keepThroughStep < step) continue;
                next.crown(s, time);
                drawStrip(t, ox, oy, oz, prev.crown, next.crown);
                next.crown[3].bead(t, ox, oy, oz, 0.016F + s.ridge * 0.047F);
                Section swap = prev;
                prev = next;
                next = swap;
            }
        }
        float jet = rebound(time - REBOUND);
        if (jet > 0) {
            float jetAlpha = jetVisibility(eyeX, eyeY, eyeZ);
            Section prev = first, next = second;
            prev.jet(spokes[0], jet, jetAlpha);
            int stride = step == 1 ? 4 : 8;
            for (int i = stride; i <= spokes.length; i += stride) {
                next.jet(spokes[i == spokes.length ? 0 : i], jet, jetAlpha);
                drawStrip(t, ox, oy, oz, prev.jet, next.jet);
                Section swap = prev;
                prev = next;
                next = swap;
            }
        }
        float detail = Math.min(1, Math.max(0, 2 - (float) distance / (6 * scale)));
        for (Drop drop : drops) {
            if (drop.size < minDropSize) continue;
            float age = time - drop.delay;
            if (age <= 0) continue;
            if (age < drop.landing) drop.draw(t, ox, oy, oz, age);
            else if (detail > 0 && drop.size >= 0.023F * scale) drop.impact(t, ox, oy, oz, age, detail);
        }
    }

    static int detailStep(double distanceInRadii) {
        return distanceInRadii < 6 ? 1 : distanceInRadii < 13 ? 2 : 4;
    }

    // The cavity closes quickly. The faster drops keep rising as the base falls away.
    static float rebound(float age) {
        float drain = Math.max(0, age - 1.6F);
        return flight(age, 0.24F) / (1 + 0.26F * drain * drain);
    }

    static float flight(float time, float lift) {
        return Math.max(0, time * (lift - 0.5F * GRAVITY * time));
    }

    private void drawStrip(Tessellator t, double ox, double oy, double oz, Point[] a, Point[] b) {
        for (int i = 1; i < a.length; i++) {
            if (a[i - 1].alpha + b[i - 1].alpha + a[i].alpha + b[i].alpha == 0) continue;
            a[i - 1].draw(t, ox, oy, oz);
            b[i - 1].draw(t, ox, oy, oz);
            b[i].draw(t, ox, oy, oz);
            a[i].draw(t, ox, oy, oz);
        }
    }

    // A narrow strip only covers the moving band. The texture supplies the crest and trough.
    private void ripple(Tessellator t, double ox, double oy, double oz, float time, float viewX, float viewZ) {
        float wave = time / DURATION;
        float radius = scale * (0.27F + 1.45F * wave * (2 - wave));
        float band = scale * (0.125F + 0.08F * wave);
        float amplitude = Math.min(time, 1) * (1 - wave);
        double y = oy + 0.017F * scale;
        int stride = step == 1 ? 2 : 4;
        Spoke prev = spokes[0];
        for (int i = stride; i <= spokes.length; i += stride) {
            Spoke next = spokes[i == spokes.length ? 0 : i];
            tint(t, 0.88F, amplitude * (0.5F + 0.25F * (prev.noise + next.noise)));
            double u0 = 0.75 + 0.245 * (prev.dx * viewX + prev.dz * viewZ);
            double u1 = 0.75 + 0.245 * (next.dx * viewX + next.dz * viewZ);
            float a = radius + band * 0.17F * (prev.noise - 0.5F);
            float b = radius + band * 0.17F * (next.noise - 0.5F);
            t.addVertexWithUV(ox + prev.dx * (a - band), y, oz + prev.dz * (a - band), u0, 0.5);
            t.addVertexWithUV(ox + next.dx * (b - band), y, oz + next.dz * (b - band), u1, 0.5);
            t.addVertexWithUV(ox + next.dx * (b + 0.65F * band), y, oz + next.dz * (b + 0.65F * band), u1, 1);
            t.addVertexWithUV(ox + prev.dx * (a + 0.65F * band), y, oz + prev.dz * (a + 0.65F * band), u0, 1);
            prev = next;
        }
    }

    private void tint(Tessellator t, float foam, float alpha) {
        t.setColorRGBA_F(r + (1 - r) * foam, g + (1 - g) * foam, b + (1 - b) * foam, alpha);
    }

    private static final class Spoke {

        final float dx, dz, ridge, noise;
        final int keepThroughStep;

        Spoke(double angle, float ridge, float noise, int keepThroughStep) {
            dx = (float) Math.cos(angle);
            dz = (float) Math.sin(angle);
            this.ridge = ridge;
            this.noise = noise;
            this.keepThroughStep = keepThroughStep;
        }
    }

    private final class Section {

        final Point[] crown = { new Point(), new Point(), new Point(), new Point() };
        final Point[] jet = { new Point(), new Point(), new Point(), new Point(), new Point(), new Point() };

        void crown(Spoke s, float time) {
            float lift = 0.147F + 0.103F * s.ridge + 0.081F * s.noise;
            float height = flight(time, lift);
            float spread = time * (0.071F + 0.054F * s.noise);
            float foot = 0.28F + spread * 0.54F;
            float edge = 0.28F + spread + 0.26F * height;
            // The sheet thins as it spreads, leaving the thicker rim to break into beads.
            float alpha = Math.min(1, height * 6) * Math.min(1, (CROWN_TICKS - time) * 0.16F);
            float thickness = 0.4F + 0.6F * s.noise;
            crown[0].set(s, foot, -0.02F, 0.12F, 0.18F * alpha);
            crown[1].set(
                s,
                foot + 0.25F * (edge - foot),
                height * 0.43F,
                0.37F + s.noise * 0.30F,
                alpha * 0.41F * thickness);
            crown[2].set(s, edge - 0.04F * alpha, height * (0.76F + 0.16F * s.noise), 0.72F, alpha * 0.48F * thickness);
            crown[3].set(s, edge, height, 0.97F, alpha * thickness * 0.78F);
        }

        void jet(Spoke s, float rise, float visibility) {
            float alpha = visibility * Math.min(1, rise * 9);
            float width = 0.105F + 0.045F * s.noise + 0.035F * s.ridge;
            float height = rise * (0.84F + 0.14F * s.ridge + 0.12F * s.noise);
            jet[0].set(s, 0.42F, 0, 0.10F, 0);
            jet[1].set(s, width * 1.65F, height * 0.16F, 0.18F, alpha * 0.26F);
            jet[2].set(s, width, height * 0.48F, 0.28F + s.noise * 0.18F, alpha * 0.50F);
            jet[3].set(s, width * 0.74F, height * 0.79F, 0.59F, alpha * 0.41F);
            jet[4].set(s, width * 0.47F, height, 0.84F, alpha * 0.6F);
            jet[5].set(s, 0, rise, 0.67F, alpha * 0.28F);
            jet[3].lean(rise * 0.07F);
            jet[4].lean(rise * 0.13F);
            jet[5].lean(rise * 0.13F);
        }
    }

    private final class Point {

        float px, py, pz, foam, alpha;

        void set(Spoke s, float radius, float height, float foam, float alpha) {
            px = s.dx * radius * scale;
            pz = s.dz * radius * scale;
            py = height * scale;
            this.foam = foam;
            this.alpha = alpha;
        }

        void bead(Tessellator t, double ox, double oy, double oz, float radius) {
            if (alpha <= 0) return;
            double cx = ox + px, cy = oy + py, cz = oz + pz;
            float size = scale * radius * Math.min(1, alpha * 2);
            float ux = ActiveRenderInfo.rotationX * size, uz = ActiveRenderInfo.rotationZ * size;
            float vx = ActiveRenderInfo.rotationYZ * size, vy = ActiveRenderInfo.rotationXZ * size;
            float vz = ActiveRenderInfo.rotationXY * size;
            tint(t, 0.97F, alpha);
            t.addVertexWithUV(cx - ux - vx, cy - vy, cz - uz - vz, 0, 0.5);
            t.addVertexWithUV(cx + ux - vx, cy - vy, cz + uz - vz, 0.5, 0.5);
            t.addVertexWithUV(cx + ux + vx, cy + vy, cz + uz + vz, 0.5, 0);
            t.addVertexWithUV(cx - ux + vx, cy + vy, cz - uz + vz, 0, 0);
        }

        void lean(float amount) {
            px += spokes[0].dx * scale * amount;
            pz += spokes[0].dz * scale * amount;
        }

        void draw(Tessellator t, double ox, double oy, double oz) {
            if (shader) {
                // Shader water may be quite different from the underlying blue block texture.
                tint(t, 0.88F, 1);
                double u = (TILE + 0.5 + foam * (TILE - 1)) / (2 * TILE);
                double v = (0.5 + alpha * (TILE - 1)) / (2 * TILE);
                t.addVertexWithUV(ox + px, oy + py, oz + pz, u, v);
            } else {
                tint(t, foam, alpha);
                t.addVertexWithUV(ox + px, oy + py, oz + pz, 0.25, 0.25);
            }
        }
    }

    private final class Drop {

        final float dx, dz, lift, speed, delay, size, origin, landing;
        private boolean checked, landed;

        Drop(Spoke direction, float speed, float lift, boolean jet, ThreadLocalRandom random) {
            dx = direction.dx + (random.nextFloat() - 0.5F) * 0.33F;
            dz = direction.dz + (random.nextFloat() - 0.5F) * 0.33F;
            this.lift = lift;
            landing = 2 * lift / GRAVITY;
            this.speed = speed;
            delay = (jet ? REBOUND : 0) + random.nextFloat() * 1.8F;
            origin = jet ? 0 : 0.26F;
            size = scale * (jet ? 0.017F + random.nextFloat() * 0.033F
                : 0.006F + random.nextFloat() * random.nextFloat() * 0.03F);
        }

        void impact(Tessellator t, double ox, double oy, double oz, float age, float detail) {
            float progress = (age - landing) / DROP_RIPPLE_TICKS;
            if (progress <= 0 || progress >= 1) return;
            float radius = (origin + speed * landing) * scale;
            double px = dx * radius, pz = dz * radius;
            if (!checked) {
                double surface = WetnessFluidHelper.getSplashFluidSurfaceY(
                    world,
                    MathHelper.floor_double(x + px),
                    MathHelper.floor_double(y - 0.01),
                    MathHelper.floor_double(z + pz));
                landed = Math.abs(surface - y) < 0.06;
                checked = true;
            }
            if (!landed) return;
            float amplitude = detail * Math.min(1, progress * 6) * (1 - progress) * (1 - progress);
            float half = (0.045F + 0.24F * progress) * scale / 0.8F;
            double cx = ox + px, cy = oy + 0.017F * scale, cz = oz + pz;
            tint(t, 0.8F, amplitude * 0.55F);
            t.addVertexWithUV(cx - half, cy, cz - half, 0, 0.5);
            t.addVertexWithUV(cx + half, cy, cz - half, 0.5, 0.5);
            t.addVertexWithUV(cx + half, cy, cz + half, 0.5, 1);
            t.addVertexWithUV(cx - half, cy, cz + half, 0, 1);
        }

        void draw(Tessellator t, double ox, double oy, double oz, float age) {
            float height = flight(age, lift);
            if (height <= 0) return;
            float radius = (origin + speed * age) * scale;
            double cx = ox + dx * radius, cy = oy + height * scale, cz = oz + dz * radius;
            // Suppress drops that would fill the screen as the camera passes through them.
            double rx = cx - ActiveRenderInfo.objectX, ry = cy - ActiveRenderInfo.objectY,
                rz = cz - ActiveRenderInfo.objectZ;
            float near = (float) Math.min(1, (rx * rx + ry * ry + rz * rz) * 4);
            float width = size * Math.min(1, height * 9) * near;
            // Stretch a round bead in the direction of travel. The stretch vanishes at low speed.
            float vertical = lift - GRAVITY * age;
            float vx = dx * speed, vz = dz * speed;
            float right = vx * ActiveRenderInfo.rotationX + vz * ActiveRenderInfo.rotationZ;
            float up = vx * ActiveRenderInfo.rotationYZ + vertical * ActiveRenderInfo.rotationXZ
                + vz * ActiveRenderInfo.rotationXY;
            float ux = width * (ActiveRenderInfo.rotationX + 7 * right * vx);
            float uy = width * (7 * right * vertical);
            float uz = width * (ActiveRenderInfo.rotationZ + 7 * right * vz);
            float ax = width * (ActiveRenderInfo.rotationYZ + 7 * up * vx);
            float ay = width * (ActiveRenderInfo.rotationXZ + 7 * up * vertical);
            float az = width * (ActiveRenderInfo.rotationXY + 7 * up * vz);
            tint(t, 0.52F, 0.62F);
            t.addVertexWithUV(cx - ux - ax, cy - uy - ay, cz - uz - az, 0, 0.5);
            t.addVertexWithUV(cx + ux - ax, cy + uy - ay, cz + uz - az, 0.5, 0.5);
            tint(t, 1, 0.98F);
            t.addVertexWithUV(cx + ux + ax, cy + uy + ay, cz + uz + az, 0.5, 0);
            t.addVertexWithUV(cx - ux + ax, cy - uy + ay, cz - uz + az, 0, 0);
        }
    }
}
