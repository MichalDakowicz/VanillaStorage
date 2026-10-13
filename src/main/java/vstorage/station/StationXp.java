package vstorage.station;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import java.util.ArrayList;
import net.neoforged.neoforge.network.PacketDistributor;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.payload.StationBankPayload;

/**
 * The Tool Link's experience bank (OVERVIEW §4.10).
 *
 * <p><b>Why a bank exists at all:</b> a remote grindstone spawns its orbs at the grindstone
 * ({@code GrindstoneMenu} awards them at {@code Vec3.atCenterOf(pos)}), and a player operating it from sixty
 * blocks away never sees them. §4.10's answer is that XP-producing stations <em>claim</em> rather than drop: the
 * orbs are caught, the points are banked on the Tool Link, and the station's screen grows a Claim XP button.
 *
 * <p><b>A full bank refuses; it never voids.</b> The cap is a real refusal — the orbs are left in the world where
 * the station made them, so the experience still exists and can be collected by walking there. Deleting the
 * overflow would be the one place in the mod that destroys something a player earned, which §5.6 forbids for
 * items and there is no reason to permit for experience.
 *
 * <p>No furnace ticker or network scan lives here. Banking follows orb creation, an open menu's output
 * changes, opening the station or pressing Claim. Furnace subclasses use their real earned-smelting ledger.
 */
public final class StationXp {
    private StationXp() {}

    /**
     * Banks an orb's value against the Tool Link that owns the station it appeared at.
     *
     * @return true when the orb was taken, i.e. when the caller should cancel it
     */
    public static boolean capture(ServerLevel level, Player player, StationSession.Open open, int points) {
        NetworkGraphData data = NetworkGraphData.get(level);
        // Whole orbs or none. An orb's value is decided when it is created and there is no way to take half of
        // one without editing the entity, so a partial acceptance would either bank points twice or lose them.
        // Refusing the whole orb leaves it in the world, where the experience still exists.
        int cap = VSConfig.SERVER.xpBankCap.get();
        if ((long) data.bankedXp(open.linkPos()) + points > cap) {
            // §4.10 — "XP bank full — claim it first", said rather than silently doing nothing.
            if (player instanceof ServerPlayer recipient) recipient.sendSystemMessage(
                    net.minecraft.network.chat.Component.translatable("hint.vstorage.xp_bank_full"), true);
            return false;
        }

        data.bankXp(open.linkPos(), points);
        // Unattended native grinding has no connection; its bank appears in the next normal menu sync.
        if (player instanceof ServerPlayer recipient) send(recipient, data, open.linkPos());
        return true;
    }

    /**
     * Hands a player what their open station's Tool Link has banked.
     *
     * <p>The link comes from the server's own session record, never from the packet, so there is no way to claim
     * a bank belonging to a station you are not looking at.
     */
    public static void claim(ServerPlayer player) {
        StationSession.Open open = StationSession.of(player);
        if (open == null) {
            return;
        }

        // Wireless inline pages can operate across dimensions; the bank belongs to the Tool Link's level.
        ServerLevel level = player.level().getServer().getLevel(open.networkDimension());
        if (level == null) return;
        if (!valid(player, level, open)) return;

        NetworkGraphData data = NetworkGraphData.get(level);
        int points = data.takeBankedXp(open.linkPos());
        // Empty the old bank first so freshly cooked XP has room, including output already removed by hoppers.
        harvestFurnace(player, level, data, open);
        points += data.takeBankedXp(open.linkPos());
        if (points > 0) {
            // Given as points straight into the player rather than as orbs at their feet: orbs can be missed,
            // and this is experience that has already been earned once and set aside.
            player.giveExperiencePoints(points);
        }
        send(player, data, open.linkPos());
    }

    /** Tells a player's open station screen what its bank holds. */
    public static void send(ServerPlayer player, NetworkGraphData data, long linkPos) {
        StationSession.Open open = StationSession.of(player);
        if (open != null && open.linkPos() == linkPos) {
            ServerLevel level = player.level().getServer().getLevel(open.networkDimension());
            if (level != null && valid(player, level, open)) harvestFurnace(player, level, data, open);
        }
        int held = data.bankedXp(linkPos);
        PacketDistributor.sendToPlayer(
                player, new StationBankPayload(held, held >= VSConfig.SERVER.xpBankCap.get(), true));
    }

    /** Furnace subclasses include the furnace, smoker and blast furnace; pack-defined orb stations keep their tag. */
    public static boolean banksAt(ServerLevel level, BlockPos station, NetworkGraphData data, long linkPos) {
        return level.getBlockState(station).is(vstorage.registry.VSTags.Blocks.XP_STATIONS)
                || level.getBlockEntity(station) instanceof AbstractFurnaceBlockEntity
                || data.bankedXp(linkPos) > 0;
    }

    /** Native slot sync already observes output changes; reuse that event instead of adding a furnace ticker. */
    public static void watchFurnace(ServerPlayer player, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        if (!(menu instanceof net.minecraft.world.inventory.AbstractFurnaceMenu)) return;
        var selected = StationSession.of(player);
        if (selected == null) return;
        menu.addSlotListener(new net.minecraft.world.inventory.ContainerListener() {
            @Override public void slotChanged(net.minecraft.world.inventory.AbstractContainerMenu changed,
                    int slot, net.minecraft.world.item.ItemStack stack) {
                if (slot != 2 || !selected.equals(StationSession.of(player))) return;
                ServerLevel level = player.level().getServer().getLevel(selected.networkDimension());
                if (level != null && level.getBlockEntity(BlockPos.of(selected.stationPos()))
                        instanceof AbstractFurnaceBlockEntity furnace && !furnace.recipesUsed.isEmpty())
                    send(player, NetworkGraphData.get(level), selected.linkPos());
            }
            @Override public void dataChanged(net.minecraft.world.inventory.AbstractContainerMenu changed,
                    int id, int value) {}
        });
    }

    /** Recheck the adopted block and reach rather than trusting a session left over from a broken link. */
    private static boolean valid(ServerPlayer player, ServerLevel level, StationSession.Open open) {
        BlockPos link = BlockPos.of(open.linkPos());
        BlockPos station = BlockPos.of(open.stationPos());
        if (!station.equals(StationLinks.stationOf(level, link))) return false;
        NetworkGraphData data = NetworkGraphData.get(level);
        int network = data.wiring().networkAt(open.linkPos());
        if (data.statusOf(network) != vstorage.network.graph.NetworkStatus.ACTIVE) return false;
        if (!open.wireless()) return data.networkAt(BlockPos.of(open.terminalPos())) == network
                && player.containerMenu.stillValid(player);
        if (open.wirelessLink() == null) return false;
        var reach = vstorage.wireless.WirelessReach.resolve(player.level(), open.wirelessLink(), player);
        return reach.connected() && reach.network() == network;
    }

    /**
     * Collects vanilla's earned smelting ledger on open, result pickup or claim, never on a tick (§4.10, §10).
     * Vanilla awards furnace XP at the player's position and its public pop method leaves the ledger intact.
     * Reading and retiring that ledger once avoids both missed cross-dimension orbs and double payment.
     * Rounding matches vanilla; overflow remains as real XP beside the furnace (§5.6).
     */
    private static void harvestFurnace(ServerPlayer player, ServerLevel level, NetworkGraphData data,
            StationSession.Open open) {
        BlockPos station = BlockPos.of(open.stationPos());
        if (!(level.getBlockEntity(station) instanceof AbstractFurnaceBlockEntity furnace)
                || furnace.recipesUsed.isEmpty()) return;
        var earned = new ArrayList<>(furnace.recipesUsed.reference2IntEntrySet());
        var recipes = new ArrayList<RecipeHolder<?>>();
        int overflow = 0;
        for (var entry : earned) {
            var holder = level.recipeAccess().byKey(entry.getKey()).orElse(null);
            if (holder == null || !(holder.value() instanceof AbstractCookingRecipe cooking)) continue;
            float exact = entry.getIntValue() * cooking.experience();
            int points = Mth.floor(exact);
            if (Mth.frac(exact) != 0 && level.getRandom().nextFloat() < Mth.frac(exact)) points++;
            overflow += points - data.bankXp(open.linkPos(), points);
            recipes.add(holder);
            furnace.recipesUsed.removeInt(entry.getKey());
        }
        furnace.setChanged();
        player.awardRecipes(recipes);
        for (var recipe : recipes) player.triggerRecipeCrafted(recipe,
                java.util.List.of(furnace.getItem(0), furnace.getItem(1), furnace.getItem(2)));
        if (overflow > 0) ExperienceOrb.award(level, Vec3.atCenterOf(station), overflow);
    }

    /**
     * Pops a broken Tool Link's bank out as orbs (§4.10).
     *
     * <p>Orbs rather than points, because there is no player to hand them to: the block can be broken by a
     * creeper, or by somebody who is not the person who banked them. Dropping them where the block stood is the
     * same answer breaking a container gives.
     */
    public static void dropOnBreak(ServerLevel level, BlockPos linkPos) {
        NetworkGraphData data = NetworkGraphData.get(level);
        int points = data.takeBankedXp(linkPos.asLong());
        if (points > 0) {
            ExperienceOrb.award(level, Vec3.atCenterOf(linkPos), points);
        }
    }
}
