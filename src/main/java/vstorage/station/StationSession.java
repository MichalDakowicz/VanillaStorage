package vstorage.station;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.wireless.WirelessLink;

/**
 * One player's open remote workstation: the reach that keeps it open, and which Tool Link owns it (§4.10).
 *
 * <p><b>Native workstation menus close when the player walks away from their blocks.</b> That check
 * is a distance, and it is not a distance we can intercept: {@code AbstractContainerMenu#stillValid} and
 * {@code Container#stillValidBlockEntity} both end at {@code Player#isWithinBlockInteractionRange}, which reads
 * the {@code block_interaction_range} attribute and nothing else. So a remote menu opened naively opens and
 * shuts again on the next tick — which is worse than refusing, because it looks like a bug rather than a rule.
 *
 * <p>The native-screen fallback raises the attribute while the remote menu is open. Integrated vanilla pages
 * keep the terminal menu active and only record the session for XP banking.
 *
 * <p><b>The ceiling is the attribute's, and it is 64 blocks.</b> {@code BLOCK_INTERACTION_RANGE} is a
 * {@code RangedAttribute} capped at 64, so a station further away than that cannot be opened this way at all —
 * the row says so instead of opening a screen that would shut itself. Integrated vanilla pages have no such
 * reach ceiling because their active menu remains the terminal.
 *
 * <p><b>The session is also what makes XP banking possible.</b> A remote grindstone spawns its orbs at the
 * grindstone, which is nowhere near the player, so §4.10 has the Tool Link bank them instead. Knowing that an
 * orb appearing at a particular block belongs to a particular Tool Link is exactly what this map is for, and it
 * is why the set is kept rather than only the attribute: an empty map is also how the orb listener costs a level
 * with no remote screens open nothing at all.
 */
public final class StationSession {
    private StationSession() {}

    /** One id, so a second remote open replaces the first modifier rather than stacking with it. */
    private static final Identifier MODIFIER_ID = VanillaStorage.id("remote_station");

    /**
     * The attribute's own ceiling. Duplicated here as a constant because the refusal has to be decided
     * <em>before</em> the menu opens, and the attribute would silently clamp instead of refusing.
     */
    public static final double MAX_REACH = 64.0;

    /** A little slack, so a station right on the boundary does not close itself when the player steps back. */
    private static final double SLACK = 3.0;

    /** How far from the station an experience orb may appear and still be counted as the station's (§4.10). */
    public static final double ORB_RADIUS = 3.0;

    /** Which Tool Link a player's open station belongs to, and where the station is. */
    public record Open(
            long linkPos, long stationPos, long terminalPos,
            ResourceKey<Level> networkDimension, boolean wireless, boolean crafting,
            @Nullable WirelessLink wirelessLink) {}

    /**
     * Server-side and keyed by player, because a session is a property of one player's open screen.
     *
     * <p>A plain map rather than a data attachment: it must not be persisted. A session that survived a restart
     * would be reach granted to a player who is looking at nothing.
     */
    private static final Map<UUID, Open> OPEN = new HashMap<>();
    /** Native synchronous take owns its XP even if another remote session is nearby. */
    private static @Nullable Owner scopedCapture;
    private static final Set<UUID> SKIP_NEXT_CLOSE = new HashSet<>();

    /**
     * Grants enough reach to keep {@code station}'s menu open, or returns false when it is out of reach.
     *
     * <p>Measured from the eye to the block's own box, exactly as the checks this is defeating measure it, so
     * "granted" and "the menu stays open" cannot disagree.
     */
    public static boolean grant(
            ServerPlayer player, BlockPos link, BlockPos station, BlockPos terminal,
            ResourceKey<Level> networkDimension, boolean wireless, boolean crafting,
            @Nullable WirelessLink wirelessLink) {
        double needed = Math.sqrt(new AABB(station).distanceToSqr(player.getEyePosition())) + SLACK;
        if (needed > MAX_REACH) {
            return false;
        }

        AttributeInstance reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        if (reach == null) {
            return false;
        }
        // Replaced rather than added to: the modifier is keyed by id, and a player who opens one station after
        // another must not accumulate reach.
        reach.removeModifier(MODIFIER_ID);
        reach.addTransientModifier(
                new AttributeModifier(MODIFIER_ID, needed, AttributeModifier.Operation.ADD_VALUE));
        if (OPEN.containsKey(player.getUUID())) {
            // Opening a second linked station closes the first menu after the new grant is recorded.
            SKIP_NEXT_CLOSE.add(player.getUUID());
        }
        OPEN.put(player.getUUID(), new Open(
                link.asLong(), station.asLong(), terminal.asLong(), networkDimension, wireless, crafting, wirelessLink));
        return true;
    }

    public static boolean grantNext(ServerPlayer player, BlockPos link, BlockPos station, Open previous) {
        return grant(player, link, station, BlockPos.of(previous.terminalPos()),
                previous.networkDimension(), previous.wireless(), previous.crafting(), previous.wirelessLink());
    }

    /** Inline station needs Tool Link identity for XP, but no reach grant or menu transition. */
    public static void selectInline(
            ServerPlayer player, BlockPos link, BlockPos station, BlockPos terminal,
            ResourceKey<Level> networkDimension, boolean wireless, boolean crafting,
            @Nullable WirelessLink wirelessLink) {
        OPEN.put(player.getUUID(), new Open(link.asLong(), station.asLong(), terminal.asLong(),
                networkDimension, wireless, crafting, wirelessLink));
    }

    /** Scope native salvage grinding XP to its Tool Link without changing the player's menu or reach. */
    public static <T> T withInlineSelection(Player player, Open selected, Supplier<T> action) {
        Open previous = OPEN.put(player.getUUID(), selected);
        Owner previousCapture = scopedCapture;
        scopedCapture = new Owner(player.getUUID(), selected, player);
        try {
            return action.get();
        } finally {
            scopedCapture = previousCapture;
            if (previous == null) OPEN.remove(player.getUUID());
            else OPEN.put(player.getUUID(), previous);
        }
    }

    /** Native menu close normally returns the cursor stack to inventory; a page switch keeps it held. */
    public static <T> T withCarried(ServerPlayer player, Supplier<T> changePage) {
        ItemStack carried = player.containerMenu.getCarried().copy();
        if (carried.isEmpty()) {
            return changePage.get();
        }
        player.containerMenu.setCarried(ItemStack.EMPTY);
        try {
            return changePage.get();
        } finally {
            player.containerMenu.setCarried(carried);
        }
    }

    /** Ignore only the close caused by switching between two station menus. */
    public static void onMenuClosed(ServerPlayer player) {
        if (SKIP_NEXT_CLOSE.remove(player.getUUID())) {
            return;
        }
        revoke(player);
    }

    /** A backpack host closing for a modded native station must not revoke the new station's reach grant. */
    public static void keepAcrossMenuSwitch(ServerPlayer player) {
        SKIP_NEXT_CLOSE.add(player.getUUID());
    }

    /**
     * Takes the granted reach back and forgets the session.
     *
     * <p>Called from the container-close hook, which fires for every way a menu can end — the screen being
     * shut, the player dying, a disconnect, another menu opening on top. Idempotent, because most of those
     * calls are for menus that never had a grant in the first place.
     */
    public static void revoke(ServerPlayer player) {
        SKIP_NEXT_CLOSE.remove(player.getUUID());
        StationPanel.clear(player);
        AttributeInstance reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        if (reach != null) {
            reach.removeModifier(MODIFIER_ID);
        }
        OPEN.remove(player.getUUID());
    }

    /** The station this player has open remotely, or {@code null}. */
    public static @Nullable Open of(ServerPlayer player) {
        return OPEN.get(player.getUUID());
    }

    /** Whether anybody has a remote station open. The orb listener's early-out (§10). */
    public static boolean none() {
        return OPEN.isEmpty();
    }

    /** A session and whose it is, for the orb listener: the message and the packet both need the player. */
    public record Owner(UUID player, Open open, @Nullable Player directPlayer) {}

    /**
     * The session an experience orb at this position belongs to, or {@code null}.
     *
     * <p>Walks the open sessions, which is a map with as many entries as there are players looking at a remote
     * screen — nearly always zero, occasionally one. The alternative, asking the graph which Tool Link is near
     * an orb, would be a lookup for every orb any mob in the world ever dropped.
     */
    public static @Nullable Owner owningOrbAt(ResourceKey<Level> dimension, net.minecraft.world.phys.Vec3 orb) {
        if (scopedCapture != null && scopedCapture.open().networkDimension().equals(dimension)
                && net.minecraft.world.phys.Vec3.atCenterOf(BlockPos.of(scopedCapture.open().stationPos())).distanceToSqr(orb)
                        <= ORB_RADIUS * ORB_RADIUS) return scopedCapture;
        for (Map.Entry<UUID, Open> entry : OPEN.entrySet()) {
            if (!entry.getValue().networkDimension().equals(dimension)) {
                continue;
            }
            BlockPos station = BlockPos.of(entry.getValue().stationPos());
            if (new AABB(station).inflate(ORB_RADIUS).contains(orb)) {
                return new Owner(entry.getKey(), entry.getValue(), null);
            }
        }
        return null;
    }
}
