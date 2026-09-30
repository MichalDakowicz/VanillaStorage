package vstorage.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import vstorage.VanillaStorage;

/**
 * Every tag the mod reads.
 *
 * <p>These are the mod's datapack seams: which blocks count as storage, which containers must never be
 * networked, what priority a third-party drawer gets, what a rack refuses, what may not be salvaged.
 * A pack author changes behaviour by editing data, not by asking for a code change — which is why
 * cluster membership and container defaults are tag-driven in the first place (OVERVIEW §3.1, §5.5).
 */
public final class VSTags {
    private VSTags() {}

    public static final class Blocks {
        /**
         * OVERVIEW §3.1 — blocks that count as cluster members, i.e. whose touching faces fuse two
         * containers into one cluster. Pack-configurable so "does a shulker box count" stays a data
         * decision.
         */
        public static final TagKey<Block> CLUSTER_MEMBERS = block("cluster_members");

        /**
         * OVERVIEW §4.2 — containers that must never be networked at all, whatever else they expose.
         * Checked before {@link #CLUSTER_MEMBERS}.
         */
        public static final TagKey<Block> BLACKLISTED_CONTAINERS = block("blacklisted_containers");

        /** OVERVIEW §5.5 — drawer-like storage: default +20 insert / +20 extract, so drawer-first needs no setup. */
        public static final TagKey<Block> PRIORITY_DRAWER_LIKE = block("priority/drawer_like");

        /** OVERVIEW §5.5 — racks: default +25 / +25, so gear never touches a chest while rack space exists. */
        public static final TagKey<Block> PRIORITY_RACK = block("priority/rack");

        /** OVERVIEW §5.5 — high-capacity bulk storage: default +10 / +10. */
        public static final TagKey<Block> PRIORITY_BULK = block("priority/bulk");

        /** OVERVIEW §5.5 — archive storage, kept out of the working set: default −10 insert / −50 extract. */
        public static final TagKey<Block> PRIORITY_ARCHIVE = block("priority/archive");

        /**
         * OVERVIEW §5.5, §4.9 — mobile storage: default −20 / −20, so a docked pack is read and drawn from
         * like anything else but is never where a deposit lands first.
         */
        public static final TagKey<Block> PRIORITY_DOCK = block("priority/dock");

        /**
         * OVERVIEW §4.10 — workstations a Tool Link refuses even though they provide a menu. The Tool
         * Link's rule is otherwise open-ended by design, so this tag is the exception list rather than
         * the allow list.
         */
        public static final TagKey<Block> UNLINKABLE_STATIONS = block("unlinkable_stations");

        /**
         * OVERVIEW §4.10 — orb-producing stations whose screen grows a <b>Claim XP</b> button remotely.
         *
         * <p>An allow list, unlike {@link #UNLINKABLE_STATIONS}, and the asymmetry is the point. "Can this be
         * linked" is answerable from the block itself — it has a menu or it does not — but "does operating this
         * spawn experience orbs at the block rather than at the player" is not answerable from anything a block
         * exposes. Only vanilla's grindstone does it: a furnace awards its experience to the player directly
         * (see {@code FurnaceResultSlot}), and an anvil or enchanting table consumes levels rather than
         * producing them.
         *
         * <p>Round 4 found the cost of not having this list: the bank was armed on <em>every</em> remote open,
         * so a Claim XP button reading zero appeared over a remote furnace, a remote chest and a remote anvil —
         * "xp ... appears in every block". A button that is always there and always zero teaches a player to
         * ignore the one place it means something.
         *
         * <p>A modded station that awards orbs at its own block needs adding here to bank them. That is a real
         * limitation and it is a tag rather than a guess on purpose; a bank that already holds something is
         * always claimable regardless, so nothing can become permanently stuck.
         * Furnace subclasses are now recognized separately by {@code StationXp.banksAt}: they bank their
         * earned-smelting ledger, rather than relying on the orb-at-station rule represented by this tag.
         */
        public static final TagKey<Block> XP_STATIONS = block("xp_stations");

        private Blocks() {}

        private static TagKey<Block> block(String path) {
            return TagKey.create(Registries.BLOCK, VanillaStorage.id(path));
        }
    }

    public static final class Items {
        /**
         * OVERVIEW §4.13 — items an Armory Rack refuses on top of its inherent rule (max stack size 1
         * and no container contents). Rejected items route onward normally; nothing is lost.
         */
        public static final TagKey<Item> ARMORY_RACK_DENIED = item("armory_rack_denied");

        /** OVERVIEW §4.14 — items the Salvage Bench must never consume: irreplaceables and abuse cases. */
        public static final TagKey<Item> UNSALVAGEABLE = item("unsalvageable");

        /** OVERVIEW §7 — items quick deposit always keeps on the player, alongside the per-player keep list. */
        public static final TagKey<Item> NEVER_DEPOSIT = item("never_deposit");

        /**
         * OVERVIEW §4.9 — items a Backpack Dock refuses even though they carry an inventory of their own.
         * The dock's rule is open-ended by design ("the item exposes an item handler"), so this is the
         * exception list rather than the allow list, exactly as {@code unlinkable_stations} is for §4.10.
         */
        public static final TagKey<Item> UNDOCKABLE = item("undockable");

        /**
         * OVERVIEW §9.1 — whatever a third-party mod calls its blank upgrade, for the Backpack Terminal
         * Upgrade's recipe.
         *
         * <p>A tag rather than a direct ingredient because data generation runs with no Sophisticated on the
         * classpath: an {@code Ingredient} needs the item to exist, a tag entry is a string and may be marked
         * optional. Sophisticated Backpacks and Sophisticated Storage each ship their own {@code upgrade_base},
         * and both are listed, so the recipe works with either installed.
         */
        public static final TagKey<Item> UPGRADE_BASE = item("upgrade_base");

        private Items() {}

        private static TagKey<Item> item(String path) {
            return TagKey.create(Registries.ITEM, VanillaStorage.id(path));
        }
    }
}
