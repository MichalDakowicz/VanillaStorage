package vstorage.cosmetic;

/**
 * A 3x3x3 snapshot of eight-octant building shapes, with no world or network references (§8.7).
 *
 * <p><b>All native slab/stair shapes lie on the half-block grid.</b> Four longs hold the 27 shape bytes so
 * geometry keys are immutable and cheap to compare. Only chunk meshing reads neighbours; no tick work exists.
 */
public record BuildingVolume(long a, long b, long c, long d) {
    public static final int FULL = 0xFF;
    public static final int BOTTOM = 0x33;
    public static final int TOP = 0xCC;

    @FunctionalInterface
    public interface Shapes { int at(int x, int y, int z); }

    public static BuildingVolume capture(Shapes shapes) {
        long[] words = new long[4];
        int index = 0;
        for (int z = -1; z <= 1; z++) for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
            words[index / 8] |= (long) (shapes.at(x, y, z) & 0xFF) << (index % 8 * 8);
            index++;
        }
        return new BuildingVolume(words[0], words[1], words[2], words[3]);
    }

    public static BuildingVolume isolated(int shape) {
        return capture((x, y, z) -> x == 0 && y == 0 && z == 0 ? shape : 0);
    }

    public int shape(int x, int y, int z) {
        if (x < -1 || x > 1 || y < -1 || y > 1 || z < -1 || z > 1) return 0;
        int index = x + 1 + 3 * (y + 1) + 9 * (z + 1);
        long word = switch (index / 8) { case 0 -> this.a; case 1 -> this.b; case 2 -> this.c; default -> this.d; };
        return (int) (word >>> (index % 8 * 8)) & 0xFF;
    }

    /** Coordinates are half-block cells relative to the center block, including its neighbour cells. */
    public boolean solid(int x, int y, int z) {
        int shape = this.shape(Math.floorDiv(x, 2), Math.floorDiv(y, 2), Math.floorDiv(z, 2));
        int bit = Math.floorMod(x, 2) + 2 * Math.floorMod(y, 2) + 4 * Math.floorMod(z, 2);
        return (shape & 1 << bit) != 0;
    }
}
