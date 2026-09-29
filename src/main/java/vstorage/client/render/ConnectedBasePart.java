package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.cosmetic.BaseCoatJoin;
import vstorage.cosmetic.BaseCoatTile;

/**
 * One baked part with its base-coat quads re-tiled so the frame continues across a join (OVERVIEW §8.6).
 *
 * <p>The block was baked with a frame on all four edges — the picture a block standing on its own should show.
 * This class replaces that picture, per face and where necessary per quarter of a face, with whichever connected
 * tile set the neighbours call for. Functional blocks use {@code block/base/}; building blocks use the copper-baked
 * {@code block/base_building/} set. <b>Overlay quads are never touched</b>: a
 * role decoration is the block's identity (§8.1) and has nothing to do with what its frame is doing.
 *
 * <p><b>Everything is derived from the quad rather than assumed about the model.</b> Which world direction is
 * "right" on a face's texture is decided by the blockstate rotation at bake time, so the u axis of the top face
 * of an east-facing terminal does not point where the template's author would have guessed. Reading it back out
 * of the quad's own positions and UVs is a dozen lines and it is correct for every rotation, including ones added
 * later; the alternative was a table of six faces times four rotations that would be wrong the first time
 * somebody added a model state.
 *
 * <p>Three things make a quad pass straight through untouched, and each is a case where re-tiling would be a
 * guess: it is an overlay, it has no direction bucket to look neighbours up for, or its UVs are not the
 * axis-aligned rectangle this arithmetic understands. <b>A resource pack that rotates a face's UVs by anything
 * that is not a right angle therefore loses the joining frame rather than getting a corrupted one</b>, which is
 * the right way for this to fail.
 *
 * <p>Cost: built once per (part, neighbourhood) and cached by {@link PaintedBlockModel}, because the mesher asks
 * for quads seven times per part per block and §10 is the reason to care. A face that needs no splitting emits
 * the one quad it was baked with — see {@link BaseCoatTile#wholeFaceTile} — so a wall of trims stays at six quads
 * a block and only the blocks at a corner pay for four.
 */
public final class ConnectedBasePart implements BlockStateModelPart {
    /**
     * The four tiles that are not {@code block/base} itself, indexed by {@link BaseCoatTile}'s constants.
     *
     * <p>Index 0 is null on purpose: {@link BaseCoatTile#ISOLATED} is the picture already baked into the quad, so
     * the isolated case is a pass-through rather than a swap to the sprite it is holding anyway.
     */
    private static final String[] TILE_TEXTURE = {null, "interior", "column", "row", "corner"};

    private static final float EPSILON = 1.0E-5F;

    private final BlockStateModelPart original;
    private final String tilePrefix;
    private final List<BakedQuad>[] byDirection;
    private final List<BakedQuad> unculled;

    public ConnectedBasePart(BlockStateModelPart original, int neighbourhood) {
        this(original, neighbourhood, "block/base/");
    }

    @SuppressWarnings("unchecked")
    public ConnectedBasePart(BlockStateModelPart original, int neighbourhood, String tilePrefix) {
        this.original = original;
        this.tilePrefix = tilePrefix;
        this.byDirection = new List[Direction.values().length];
        for (Direction direction : Direction.values()) {
            this.byDirection[direction.get3DDataValue()] = retile(original.getQuads(direction), neighbourhood);
        }
        this.unculled = retile(original.getQuads(null), neighbourhood);
    }

    private List<BakedQuad> retile(List<BakedQuad> quads, int neighbourhood) {
        // Sized for the common case rather than the worst one: most faces answer with a single tile.
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            retileOne(quad, neighbourhood, out);
        }
        return List.copyOf(out);
    }

    private void retileOne(BakedQuad quad, int neighbourhood, List<BakedQuad> out) {
        if (FaceOverlayPart.isOverlay(quad) || quad.direction() == null) {
            out.add(quad);
            return;
        }
        Corners corners = Corners.of(quad);
        if (corners == null) {
            out.add(quad);
            return;
        }
        int ring = corners.ring(neighbourhood);

        int whole = BaseCoatTile.wholeFaceTile(ring);
        if (whole >= 0) {
            if (whole == BaseCoatTile.ISOLATED) {
                // Already the picture it was baked with, so there is nothing to do and no quad to allocate.
                out.add(quad);
                return;
            }
            TextureAtlasSprite target = sprite(whole, corners.sprite);
            if (target == null) {
                out.add(quad);
                return;
            }
            out.add(corners.sub(quad, target, corners.minU, corners.maxU, corners.minV, corners.maxV));
            return;
        }

        for (int quadrant = 0; quadrant < 4; quadrant++) {
            boolean posU = (quadrant & 1) != 0;
            boolean posV = (quadrant & 2) != 0;
            int tile = BaseCoatTile.quadrantTile(ring, posU, posV);
            TextureAtlasSprite target = sprite(tile, corners.sprite);
            if (target == null) {
                target = corners.sprite;
            }
            float midU = (corners.minU + corners.maxU) * 0.5F;
            float midV = (corners.minV + corners.maxV) * 0.5F;
            out.add(corners.sub(
                    quad,
                    target,
                    posU ? midU : corners.minU,
                    posU ? corners.maxU : midU,
                    posV ? midV : corners.minV,
                    posV ? corners.maxV : midV));
        }
    }

    /**
     * The sprite for one tile, or {@code null} for {@link BaseCoatTile#ISOLATED} — the picture already baked in.
     *
     * <p>The atlas is taken from {@code baked}, the sprite the base coat was baked with, rather than from a
     * constant. That is not only tidiness about a deprecated field: it is a guarantee. The five tiles are stitched
     * into whatever atlas the base coat itself landed in, so asking that sprite where it lives cannot pick the
     * wrong one, whereas a hardcoded atlas id silently breaks the day a resource pack or a loader change moves
     * block textures somewhere else.
     */
    private @Nullable TextureAtlasSprite sprite(int tile, TextureAtlasSprite baked) {
        String name = TILE_TEXTURE[tile];
        if (name == null) {
            return null;
        }
        // Looked up on every part construction rather than cached statically: the parts themselves are cached by
        // PaintedBlockModel, which is rebuilt from scratch on every resource reload, so a static cache here would
        // be the one thing in the chain still holding sprites from the previous atlas.
        return Minecraft.getInstance()
                .getAtlasManager()
                .get(new SpriteId(baked.atlasLocation(), VanillaStorage.id(this.tilePrefix + name)));
    }

    /**
     * A base-coat quad taken apart into the four corners of its UV rectangle.
     *
     * <p>The point of the record is that every later step — which neighbours to read, where a quadrant's corners
     * are in space, what UV to give them — is an interpolation between these four, and interpolation is exact
     * because a cube face's map from UV to position is affine.
     *
     * @param sprite the sprite the quad was baked with, either {@code block/base} or the framed building tile
     * @param position the four vertex positions, indexed by {@link #corner}
     * @param order which original vertex sits at each corner, so the rebuilt quad keeps the original winding
     */
    private record Corners(
            TextureAtlasSprite sprite,
            float minU,
            float maxU,
            float minV,
            float maxV,
            Vector3fc[] position,
            int[] order,
            Direction alongU,
            Direction alongV) {

        /** Corner index for (higher u?, higher v?), matching {@link BaseCoatTile}'s quadrant convention. */
        private static int corner(boolean posU, boolean posV) {
            return (posU ? 1 : 0) | (posV ? 2 : 0);
        }

        static @Nullable Corners of(BakedQuad quad) {
            TextureAtlasSprite sprite = quad.materialInfo().sprite();
            float minU = Float.MAX_VALUE;
            float maxU = -Float.MAX_VALUE;
            float minV = Float.MAX_VALUE;
            float maxV = -Float.MAX_VALUE;
            for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
                long packed = quad.packedUV(vertex);
                float u = UVPair.unpackU(packed);
                float v = UVPair.unpackV(packed);
                minU = Math.min(minU, u);
                maxU = Math.max(maxU, u);
                minV = Math.min(minV, v);
                maxV = Math.max(maxV, v);
            }
            if (maxU - minU < EPSILON || maxV - minV < EPSILON) {
                // A degenerate rectangle: one of the axes is a single line, so there is no quarter to take.
                return null;
            }

            float midU = (minU + maxU) * 0.5F;
            float midV = (minV + maxV) * 0.5F;
            Vector3fc[] position = new Vector3fc[4];
            int[] order = new int[4];
            for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
                long packed = quad.packedUV(vertex);
                int index = corner(UVPair.unpackU(packed) > midU, UVPair.unpackV(packed) > midV);
                if (position[index] != null) {
                    // Two vertices claiming one corner means the UVs are not an axis-aligned rectangle — a
                    // diagonal mapping, or a fold. Neither is something this arithmetic can re-tile.
                    return null;
                }
                position[index] = quad.position(vertex);
                order[index] = vertex;
            }

            Direction alongU = axisOf(position[corner(false, false)], position[corner(true, false)]);
            Direction alongV = axisOf(position[corner(false, false)], position[corner(false, true)]);
            if (alongU == null || alongV == null || alongU.getAxis() == alongV.getAxis()) {
                return null;
            }
            return new Corners(sprite, minU, maxU, minV, maxV, position, order, alongU, alongV);
        }

        /**
         * Which world direction one moves in as a texture coordinate increases.
         *
         * <p>By dominant component rather than by an exact match, because a bake applies a rotation matrix and
         * the two components that should be zero come back as small floating-point noise instead.
         */
        private static @Nullable Direction axisOf(Vector3fc from, Vector3fc to) {
            float dx = to.x() - from.x();
            float dy = to.y() - from.y();
            float dz = to.z() - from.z();
            float ax = Math.abs(dx);
            float ay = Math.abs(dy);
            float az = Math.abs(dz);
            if (ax < EPSILON && ay < EPSILON && az < EPSILON) {
                return null;
            }
            if (ax >= ay && ax >= az) {
                return dx > 0 ? Direction.EAST : Direction.WEST;
            }
            if (ay >= az) {
                return dy > 0 ? Direction.UP : Direction.DOWN;
            }
            return dz > 0 ? Direction.SOUTH : Direction.NORTH;
        }

        /** This face's eight join bits, in the texture space {@link BaseCoatTile} speaks. */
        int ring(int neighbourhood) {
            Direction againstU = this.alongU.getOpposite();
            Direction againstV = this.alongV.getOpposite();
            int ring = 0;
            if (BaseCoatJoin.face(neighbourhood, againstU)) {
                ring |= BaseCoatTile.U_NEG;
            }
            if (BaseCoatJoin.face(neighbourhood, this.alongU)) {
                ring |= BaseCoatTile.U_POS;
            }
            if (BaseCoatJoin.face(neighbourhood, againstV)) {
                ring |= BaseCoatTile.V_NEG;
            }
            if (BaseCoatJoin.face(neighbourhood, this.alongV)) {
                ring |= BaseCoatTile.V_POS;
            }
            if (BaseCoatJoin.edge(neighbourhood, againstU, againstV)) {
                ring |= BaseCoatTile.UNEG_VNEG;
            }
            if (BaseCoatJoin.edge(neighbourhood, this.alongU, againstV)) {
                ring |= BaseCoatTile.UPOS_VNEG;
            }
            if (BaseCoatJoin.edge(neighbourhood, againstU, this.alongV)) {
                ring |= BaseCoatTile.UNEG_VPOS;
            }
            if (BaseCoatJoin.edge(neighbourhood, this.alongU, this.alongV)) {
                ring |= BaseCoatTile.UPOS_VPOS;
            }
            return ring;
        }

        /**
         * The part of this quad inside a UV sub-rectangle, drawn from {@code target} instead of the base sprite.
         *
         * <p>Both halves matter and they are separate. The <em>positions</em> come from interpolating the four
         * corners, so a quarter of a face is a quarter of the geometry. The <em>UVs</em> are the sub-rectangle
         * converted to a fraction of the old sprite and back out of the new one — which is what makes a quadrant
         * show the matching quarter of its tile rather than the whole tile squeezed into a quarter of the block.
         * All five tiles being the same 16×16 is why the fraction carries over unchanged.
         */
        BakedQuad sub(BakedQuad quad, TextureAtlasSprite target, float u0, float u1, float v0, float v1) {
            Vector3fc[] positions = new Vector3fc[BakedQuad.VERTEX_COUNT];
            long[] uvs = new long[BakedQuad.VERTEX_COUNT];
            for (int index = 0; index < 4; index++) {
                boolean posU = (index & 1) != 0;
                boolean posV = (index & 2) != 0;
                float u = posU ? u1 : u0;
                float v = posV ? v1 : v0;
                int vertex = this.order[index];
                positions[vertex] = this.at(u, v);
                uvs[vertex] = UVPair.pack(
                        target.getU(this.localU(u)),
                        target.getV(this.localV(v)));
            }
            BakedQuad.MaterialInfo info = quad.materialInfo();
            return new BakedQuad(
                    positions[0],
                    positions[1],
                    positions[2],
                    positions[3],
                    uvs[0],
                    uvs[1],
                    uvs[2],
                    uvs[3],
                    quad.direction(),
                    new BakedQuad.MaterialInfo(
                            target,
                            info.layer(),
                            info.itemRenderType(),
                            info.tintIndex(),
                            info.shade(),
                            info.lightEmission(),
                            info.ambientOcclusion()),
                    quad.bakedNormals(),
                    quad.bakedColors());
        }

        /** The position on this face at a given UV, by bilinear interpolation of the four corners. */
        private Vector3fc at(float u, float v) {
            float a = (u - this.minU) / (this.maxU - this.minU);
            float b = (v - this.minV) / (this.maxV - this.minV);
            Vector3fc p00 = this.position[corner(false, false)];
            Vector3fc p10 = this.position[corner(true, false)];
            Vector3fc p01 = this.position[corner(false, true)];
            Vector3fc p11 = this.position[corner(true, true)];
            return new Vector3f(
                    mix(p00.x(), p10.x(), p01.x(), p11.x(), a, b),
                    mix(p00.y(), p10.y(), p01.y(), p11.y(), a, b),
                    mix(p00.z(), p10.z(), p01.z(), p11.z(), a, b));
        }

        private static float mix(float v00, float v10, float v01, float v11, float a, float b) {
            return v00 * (1 - a) * (1 - b) + v10 * a * (1 - b) + v01 * (1 - a) * b + v11 * a * b;
        }

        private float localU(float u) {
            return (u - this.sprite.getU0()) / (this.sprite.getU1() - this.sprite.getU0());
        }

        private float localV(float v) {
            return (v - this.sprite.getV0()) / (this.sprite.getV1() - this.sprite.getV0());
        }
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable Direction direction) {
        return direction == null ? this.unculled : this.byDirection[direction.get3DDataValue()];
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean useAmbientOcclusion() {
        return this.original.useAmbientOcclusion();
    }

    @Override
    public net.minecraft.util.TriState ambientOcclusion() {
        return this.original.ambientOcclusion();
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.original.particleMaterial();
    }

    @Override
    public @BakedQuad.MaterialFlags int materialFlags() {
        return this.original.materialFlags();
    }
}
