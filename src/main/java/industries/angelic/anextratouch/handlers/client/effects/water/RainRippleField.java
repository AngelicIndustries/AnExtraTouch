package industries.angelic.anextratouch.handlers.client.effects.water;

import java.util.Arrays;

/** One raindrop per half-block cell. The shader expands the rings between game ticks. */
public final class RainRippleField {

    public static final int SIZE = 48;
    private static final int LIFETIME = 10;
    private int[] drops = new int[SIZE * SIZE];
    private int[] next = new int[SIZE * SIZE];
    public int originX, originZ;
    private int count;

    public boolean isActive() {
        return count > 0;
    }

    public int[] pixels() {
        return drops;
    }

    public void advance(int x, int z) {
        int dx = 2 * (originX - x);
        int dz = 2 * (originZ - z);
        originX = x;
        originZ = z;
        if (count == 0) return;
        // Move and age in one pass. Never wrap an old impact onto a newly visible block.
        count = 0;
        Arrays.fill(next, 0);
        for (int i = 0; i < drops.length; i++) {
            int age = drops[i] & 255;
            if (age == 0 || age >= LIFETIME) continue;
            int col = i % SIZE + dx;
            int row = i / SIZE + dz;
            if (col < 0 || col >= SIZE || row < 0 || row >= SIZE) continue;
            next[row * SIZE + col] = drops[i] + 1;
            count++;
        }
        int[] swap = next;
        next = drops;
        drops = swap;
    }

    public boolean contains(double x, double z) {
        return x >= originX && x < originX + SIZE / 2 && z >= originZ && z < originZ + SIZE / 2;
    }

    public void impact(double x, int y, double z) {
        double u = (x - originX) * 2, v = (z - originZ) * 2;
        if (!contains(x, z) || y < 0 || y >= 256) return;
        int index = (int) v * SIZE + (int) u;
        int age = drops[index] & 255;
        // Let a fresh ring grow even in heavy rain.
        if (age > 0 && age <= 6) return;
        if (age == 0) count++;
        int ox = (int) ((u - (int) u) * 256);
        int oz = (int) ((v - (int) v) * 256);
        // RGBA8: sub-cell position, water block Y, and age plus one (zero means empty).
        drops[index] = (ox << 24) | (oz << 16) | (y << 8) | 1;
    }
}
