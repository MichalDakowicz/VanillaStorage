package vstorage.cosmetic;

import java.util.ArrayList;
import java.util.List;

/** Exposed coplanar surfaces of full blocks, slabs and stairs, including partial joins (§8.7). */
public final class BuildingSurface {
    private BuildingSurface() {}

    /** Axes and signs match vanilla face UVs. U cross V points inward because V runs down the texture. */
    public enum Face {
        DOWN(1, -1, 0, 1, 2, -1), UP(1, 1, 0, 1, 2, 1),
        NORTH(2, -1, 0, -1, 1, -1), SOUTH(2, 1, 0, 1, 1, -1),
        WEST(0, -1, 2, 1, 1, -1), EAST(0, 1, 2, -1, 1, -1);

        public final int axis, sign, uAxis, uSign, vAxis, vSign;

        Face(int axis, int sign, int uAxis, int uSign, int vAxis, int vSign) {
            this.axis = axis; this.sign = sign; this.uAxis = uAxis; this.uSign = uSign;
            this.vAxis = vAxis; this.vSign = vSign;
        }

        public int[] point(int depth, int u, int v) {
            int[] position = new int[3];
            position[this.axis] = depth;
            position[this.uAxis] = this.uSign > 0 ? u : 16 - u;
            position[this.vAxis] = this.vSign > 0 ? v : 16 - v;
            return position;
        }
    }

    public record Plane(Face face, int depth, int mask, int frameMask) {
        public boolean boundary() { return this.depth == 0 || this.depth == 16; }
        public List<SurfaceFrame.Patch> mesh() { return SurfaceFrame.mesh(this.mask, this.frameMask); }
    }

    public record Quad(Face face, int depth, SurfaceFrame.Patch patch) {
        public boolean boundary() { return this.depth == 0 || this.depth == 16; }
    }

    public static List<Plane> planes(BuildingVolume volume) {
        var result = new ArrayList<Plane>(12);
        for (Face face : Face.values()) for (int depth = 0; depth <= 16; depth += 8) {
            int inside = depth / 8 - (face.sign > 0 ? 1 : 0);
            if (inside < 0 || inside > 1) continue;
            int mask = 0, frameMask = 0;
            int[] point = new int[3];
            for (int v = -1; v <= 2; v++) for (int u = -1; u <= 2; u++) {
                point[face.axis] = inside;
                point[face.uAxis] = face.uSign > 0 ? u : 1 - u;
                point[face.vAxis] = face.vSign > 0 ? v : 1 - v;
                boolean occupied = volume.solid(point[0], point[1], point[2]);
                point[face.axis] += face.sign;
                // At an inward fold the neighbouring cell is solid on both sides of this plane. It must
                // continue the copper field without emitting a buried face. Using only visible cells for
                // both jobs framed the bottom of every riser and the adjoining edge of its lower tread.
                // Keep that solid backing for border placement; only occupied-to-empty cells are rendered.
                if (occupied) frameMask |= SurfaceFrame.bit(u, v);
                if (occupied && !volume.solid(point[0], point[1], point[2])) mask |= SurfaceFrame.bit(u, v);
            }
            if ((mask & SurfaceFrame.CENTER) != 0) result.add(new Plane(face, depth, mask, frameMask));
        }
        return List.copyOf(result);
    }

    public static List<Quad> mesh(BuildingVolume volume) {
        var result = new ArrayList<Quad>();
        for (Plane plane : planes(volume)) for (SurfaceFrame.Patch patch : plane.mesh()) {
            result.add(new Quad(plane.face(), plane.depth(), patch));
        }
        return List.copyOf(result);
    }
}
