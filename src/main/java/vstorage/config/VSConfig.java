package vstorage.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;
import vstorage.salvage.Rounding;

/**
 * Server-side configuration (OVERVIEW §13.6, §3.3, §10).
 *
 * <p>Four groups, and the split is deliberate:
 *
 * <ul>
 *   <li><b>strict</b> — the "hard mode" toggles. There is no master switch, because the three axes cost
 *       different things; a pack author should be able to harden exactly one.</li>
 *   <li><b>network</b> — soft caps. These exist for server admins, not as progression, so the defaults
 *       are generous enough that ordinary building never meets them.</li>
 *   <li><b>automation</b> — the fixed rate of the §4.7 nodes. They are the only blocks in the mod that act
 *       on their own, so their throughput is a server-side number rather than something a player upgrades.</li>
 *   <li><b>performance</b> — the diff-scan budget. This is the knob that decides whether a very large
 *       network costs the tick loop anything, and the Diagnostics tab reports the measured cost against
 *       it rather than leaving it a mystery.</li>
 * </ul>
 *
 * <p>This is a server config, not common: every value here changes gameplay or server cost, and a
 * client must never disagree with the server about them. Reads go through {@code ConfigValue#get},
 * which caches until a reload, so the routing and scan loops can query directly.
 *
 * <p><b>{@link Client} is the one exception, and it holds only things that cannot matter to anybody else.</b>
 * Whether your search box takes the keyboard when a terminal opens, and whether it talks to JEI, are properties
 * of one player's habits — they change no rule and cost the server nothing, so they must not be a server setting
 * that an admin decides for everyone. §7 has always described the auto-focus as a toggle; round 4 asked for it
 * and for the JEI link beside it.
 */
public final class VSConfig {
    public static final Server SERVER;
    public static final ModConfigSpec SERVER_SPEC;

    public static final Client CLIENT;
    public static final ModConfigSpec CLIENT_SPEC;

    static {
        Pair<Server, ModConfigSpec> server = new ModConfigSpec.Builder().configure(Server::new);
        SERVER = server.getLeft();
        SERVER_SPEC = server.getRight();

        Pair<Client, ModConfigSpec> client = new ModConfigSpec.Builder().configure(Client::new);
        CLIENT = client.getLeft();
        CLIENT_SPEC = client.getRight();
    }

    private VSConfig() {}

    public static final class Server {
        // ------------------------------------------------------------ strict (§13.6)

        /**
         * Disables the insert algorithm's top-up pass, so a stack goes wherever priority alone sends it
         * (OVERVIEW §5.1).
         */
        public final ModConfigSpec.BooleanValue noTopUpPass;

        /**
         * Stops container types from carrying priority defaults, so every cluster starts at 0/0 and all
         * ordering is something the player set (OVERVIEW §5.5).
         */
        public final ModConfigSpec.BooleanValue noContainerDefaults;

        /**
         * Stops touching containers from fusing into a cluster, so each container needs its own Storage
         * Link (OVERVIEW §3.1).
         */
        public final ModConfigSpec.BooleanValue noAutoClustering;

        // ----------------------------------------------------------- network (§3.3)

        /** Soft cap on clusters in one network. Generous by design; trim length is unlimited. */
        public final ModConfigSpec.IntValue maxClustersPerNetwork;

        /** When true, differently-coloured trims refuse to connect, giving clean sub-networks (§3.2). */
        public final ModConfigSpec.BooleanValue colorSegregation;

        /**
         * Inverts the insert tiebreak from "fill the fullest container" to "spread across the emptiest"
         * (OVERVIEW §5.1). Neither is more correct: filling up compacts storage, spreading round-robins it.
         */
        public final ModConfigSpec.BooleanValue spreadInserts;

        /**
         * The deposit trail of §7 — "(config, on)", which is the spec asking for this switch by name.
         *
         * <p>A server setting rather than a client one because the particles are spawned server-side, which is
         * how they reach everybody in the room rather than only the person who pressed the key. A player who
         * wants them off for themselves has vanilla's own particle setting.
         */
        public final ModConfigSpec.BooleanValue routingParticles;

        /**
         * Whether a network holds its own chunks loaded, so nothing on it is ever offline (§3.3, §4.11).
         *
         * <p>On by default, which reverses what §3.3 originally promised — see {@link vstorage.network.ChunkKeeper}
         * for why the honest-but-offline behaviour turned out to be the wrong trade. Off gives it back exactly.
         */
        public final ModConfigSpec.BooleanValue forceLoadChunks;

        /** The hard ceiling on chunks one level may hold loaded, whatever a player builds. */
        public final ModConfigSpec.IntValue maxForcedChunks;

        // ---------------------------------------------------------- automation (§4.7)

        /**
         * Ticks between operations for one automation node. Eight, like a hopper's transfer cooldown, because
         * the nodes are deliberately hopper-flavoured rather than a throughput upgrade (OVERVIEW §4.7).
         */
        public final ModConfigSpec.IntValue nodeInterval;

        /** Items one node moves per operation. */
        public final ModConfigSpec.IntValue nodeBatch;

        /**
         * How long a node may reuse the item list it resolved from a {@code #tag} or {@code @mod} filter entry.
         *
         * <p>Resolving one means reading what the whole network holds, which is the one thing §10 does not want
         * happening per operation. Explicit item entries never go through this path at all.
         */
        public final ModConfigSpec.IntValue nodeResolveInterval;

        // ------------------------------------------------------ crafting (§4.6)

        /** Whether the Artisan Bench works at all. A pack that does not want autocrafting turns this off. */
        public final ModConfigSpec.BooleanValue artisanBenchEnabled;

        /** How deep the planner may resolve a recipe tree, with a Sub-recipe Upgrade fitted. */
        public final ModConfigSpec.IntValue maxCraftDepth;

        /** Concurrent crafting jobs one network may have. */
        public final ModConfigSpec.IntValue maxJobsPerNetwork;

        /** Whether the Workstation Upgrade may use Tool Link stations as recipe steps (§4.10, Phase 4). */
        public final ModConfigSpec.BooleanValue allowWorkstationSteps;

        /** Items one job may produce without a Bulk Upgrade. */
        public final ModConfigSpec.IntValue maxItemsPerJob;

        /** Items one job may produce with a Bulk Upgrade. */
        public final ModConfigSpec.IntValue bulkItemsPerJob;

        // -------------------------------------------------------- salvage (§4.14, §4.15)

        /** Whether the Salvage Bench works at all. Off makes the block inert and its recipe unavailable. */
        public final ModConfigSpec.BooleanValue salvageEnabled;

        /** The fraction of an item's materials a full-durability salvage returns. Clamped below 1.0 in code. */
        public final ModConfigSpec.DoubleValue salvageEfficiency;

        /** How a fractional return becomes a whole item. */
        public final ModConfigSpec.ConfigValue<String> salvageRounding;

        /** Whether smithing templates come back. Off, because vanilla can already duplicate them (§4.14). */
        public final ModConfigSpec.BooleanValue returnTemplates;

        /** Server permission for automation; individual benches and their grinding option start off (§4.14). */
        public final ModConfigSpec.BooleanValue salvageAutomation;

        /** The durability percentage below which automation may scrap an item. */
        public final ModConfigSpec.IntValue salvageThreshold;

        // -------------------------------------------------------- wireless (§4.11)

        /** Whether a Resonator grants local wireless range at all. */
        public final ModConfigSpec.BooleanValue wirelessLocal;

        /** Whether a Beacon Uplink grants whole-dimension range (§4.11, roadmap 4.3). */
        public final ModConfigSpec.BooleanValue wirelessUnlimited;

        /** Whether an Echo Anchor lets an uplink cross dimensions (§4.11, roadmap 4.4). */
        public final ModConfigSpec.BooleanValue wirelessCrossDimension;

        /** A Resonator's radius, in blocks. */
        public final ModConfigSpec.IntValue resonatorRadius;

        /** How far a Beacon Uplink may stand from its beacon (§4.11). */
        public final ModConfigSpec.IntValue uplinkRadius;

        /**
         * Ticks between an uplink's checks that its beacon is still standing.
         *
         * <p>The one recurring cost the wireless tier has, and it is bounded by how many uplinks exist rather
         * than by anything a player builds. See {@code UplinkTracker} for why this is a timer and not an event.
         */
        public final ModConfigSpec.IntValue uplinkCheckInterval;

        // ------------------------------------------------------ tool links (§4.10)

        /**
         * How many Tool Links one network may carry before it starts warning (§4.10).
         *
         * <p>Soft, like {@link #maxClustersPerNetwork}: remote workstations are meant to be expensive in build
         * rather than forbidden, and a cap that silently refused a placement would leave a player holding a
         * block that does nothing for no stated reason.
         */
        public final ModConfigSpec.IntValue maxToolLinksPerNetwork;

        /**
         * How much experience one Tool Link may hold before it refuses more (§4.10).
         *
         * <p>1,395 is not an arbitrary number: it is exactly the experience of levels 0 to 30, so a full
         * enchantment's worth always fits and nobody is punished for disenchanting one good item before walking
         * home.
         */
        public final ModConfigSpec.IntValue xpBankCap;

        /** Ticks between one Tool Link's feeding passes (§4.10). A link with no feed filter never runs one. */
        public final ModConfigSpec.IntValue feedInterval;

        // ------------------------------------------------------- performance (§10)

        /** Ticks between diff scans of the same cluster. Clusters are spread across this window. */
        public final ModConfigSpec.IntValue scanInterval;

        /** Hard ceiling on cluster diff scans in a single tick, whatever the interval works out to. */
        public final ModConfigSpec.IntValue maxScansPerTick;

        /** Lets clusters that never change drift toward {@link #maxScanInterval} instead of being re-diffed. */
        public final ModConfigSpec.BooleanValue adaptiveBackOff;

        /** The longest a backed-off cluster may go between diff scans. */
        public final ModConfigSpec.IntValue maxScanInterval;

        private Server(ModConfigSpec.Builder builder) {
            builder.comment(
                            "Hard-mode toggles. Each one is a separate axis with its own cost, so a pack can",
                            "harden exactly one without taking the others.")
                    .push("strict");

            this.noTopUpPass = builder
                    .comment("Disable the insert top-up pass. Items then go purely by priority instead of",
                            "seeking a container that already holds them. Costs you drawer-first routing",
                            "working out of the box; buys blunt, fully predictable control.")
                    .define("noTopUpPass", false);

            this.noContainerDefaults = builder
                    .comment("Ignore container-type priority defaults. Every cluster starts at 0/0.",
                            "Costs you the pre-tuned drawer/chest/shulker ladder; buys a network where",
                            "nothing is ordered unless a player ordered it.")
                    .define("noContainerDefaults", false);

            this.noAutoClustering = builder
                    .comment("Touching containers no longer form a cluster; each container needs its own",
                            "Storage Link. Costs you the mod's central convenience; buys a much higher",
                            "build cost per networked container.")
                    .define("noAutoClustering", false);

            builder.pop();

            builder.comment(
                            "Soft caps. These exist for server admins, not as progression: the defaults are set",
                            "so that ordinary building never reaches them.")
                    .push("network");

            this.maxClustersPerNetwork = builder
                    .comment("Largest number of clusters one network may contain. Trim length is unlimited.")
                    .defineInRange("maxClustersPerNetwork", 512, 1, 65_536);

            this.colorSegregation = builder
                    .comment("Differently-dyed trims refuse to connect, so colours form separate",
                            "sub-networks. Off by default: it is a build technique, not a requirement.")
                    .define("colorSegregation", false);

            this.spreadInserts = builder
                    .comment("Insert ties go to the container with the most free slots instead of the fewest,",
                            "so a delivery spreads round-robin rather than filling one container at a time.",
                            "Off by default: filling up keeps storage compact, which is what most builds want.")
                    .define("spreadInserts", false);

            this.routingParticles = builder
                    .comment("A short trail of item particles from a terminal to the cluster a deposit went",
                            "into, so routing reads at a glance without opening the Hub's Flow tab. Drawn on",
                            "the deposit itself, never on a tick, and capped at a few destinations.")
                    .define("routingParticles", true);

            this.forceLoadChunks = builder
                    .comment("Whether a network keeps its own chunks loaded: every wiring block, every",
                            "container it has adopted, and the beacon of any Beacon Uplink on it. On, a base",
                            "you walk away from keeps working — terminals list real counts, automation nodes",
                            "keep running, and a dimension-wide uplink stays up. Off, the mod force-loads",
                            "nothing at all and out-of-range clusters are listed as offline instead, which is",
                            "cheaper and is what the design originally promised.",
                            "Chunks are held without natural mob spawning, so a storage room does not become a",
                            "mob farm while you are away, and the total is capped by maxForcedChunks.")
                    .define("forceLoadChunks", true);

            this.maxForcedChunks = builder
                    .comment("Hard ceiling on chunks one dimension may hold loaded for its networks. Reached",
                            "only by a very spread-out base: a compact storage room is one or two. Anything",
                            "past the cap is simply not held and goes offline as it would with the setting off,",
                            "and the server log says so once.")
                    .defineInRange("maxForcedChunks", 512, 1, 8192);

            builder.pop();

            builder.comment(
                            "The automation nodes (OVERVIEW section 4.7). Fixed rate, no energy: these numbers",
                            "are the whole of a node's throughput, and they are set to a hopper rather than to",
                            "a machine on purpose.")
                    .push("automation");

            this.nodeInterval = builder
                    .comment("Ticks between operations for one node. 8 is a vanilla hopper's cooldown.")
                    .defineInRange("nodeInterval", 8, 1, 1_200);

            this.nodeBatch = builder
                    .comment("Items moved per operation.")
                    .defineInRange("nodeBatch", 8, 1, 1_024);

            this.nodeResolveInterval = builder
                    .comment("Ticks a node may reuse the item list it resolved from a #tag or @mod filter",
                            "entry. Only nodes whose filter actually uses one pay for this; explicit item",
                            "entries are read directly and are always current.")
                    .defineInRange("nodeResolveInterval", 100, 1, 12_000);

            builder.pop();

            builder.comment(
                            "The Artisan Bench and its crafting planner (OVERVIEW section 4.6). Every number",
                            "here bounds work the server does on a player's behalf, which is why the depth cap",
                            "is a hard one rather than advice.")
                    .push("artisanBench");

            this.artisanBenchEnabled = builder
                    .comment("Whether the Artisan Bench works. Off means no autocrafting at all: the block still",
                            "places, and terminals grow no Craft button.")
                    // Named explicitly because NeoForge's config screen derives a key from the *leaf* name, so
                    // two sections both called "enabled" would share one label and one tooltip. See the note on
                    // Client below on why the screen's labels are worth this at all.
                    .translation("vstorage.configuration.artisanBench.enabled")
                    .define("enabled", true);

            this.maxCraftDepth = builder
                    .comment("How deep the planner may resolve a recipe tree, with a Sub-recipe Upgrade fitted.",
                            "Without that upgrade the depth is 1 whatever this says. 16 is the hard ceiling.")
                    .defineInRange("maxDepth", 6, 1, 16);

            this.maxJobsPerNetwork = builder
                    .comment("Concurrent crafting jobs one network may have.")
                    .defineInRange("maxJobsPerNetwork", 8, 1, 256);

            this.allowWorkstationSteps = builder
                    .comment("Whether the Workstation Upgrade may use Tool Link stations (furnace, smithing",
                            "table and so on) as recipe steps.")
                    .define("allowWorkstationSteps", true);

            this.maxItemsPerJob = builder
                    .comment("Items one job may produce without a Bulk Upgrade.")
                    .defineInRange("maxItemsPerJob", 64, 1, 65_536);

            this.bulkItemsPerJob = builder
                    .comment("Items one job may produce with a Bulk Upgrade.")
                    .defineInRange("bulkItemsPerJob", 1_024, 1, 262_144);

            builder.pop();

            builder.comment(
                            "The Salvage Bench (OVERVIEW section 4.14) and uncrafting by tier (4.15). The whole",
                            "feature is optional: 'enabled = false' makes the block inert and takes its recipe",
                            "away, and the uncraft chains can be removed by datapack independently.",
                            "",
                            "Crafting then salvaging is a loss at every durability level whatever is set here.",
                            "That is enforced in code, not by these defaults: a return is capped below what the",
                            "craft consumed, so 'ceil' rounding cannot turn one ingot into one ingot forever.")
                    .push("salvageBench");

            this.salvageEnabled = builder
                    .comment("Whether the Salvage Bench works. Off means the block is inert and cannot be",
                            "crafted; nothing else in the mod changes.")
                    .translation("vstorage.configuration.salvageBench.enabled")
                    .define("enabled", true);

            this.salvageEfficiency = builder
                    .comment("The fraction of an item's crafting materials a full-durability salvage returns,",
                            "before durability scaling. Values of 1.0 or more are clamped to 0.99, and the",
                            "per-ingredient result is capped below what the recipe consumed regardless.")
                    .defineInRange("efficiency", vstorage.salvage.SalvageMath.DEFAULT_EFFICIENCY, 0.0, 1.0);

            // NOT defineInList, and this is a crash rather than a style point. NeoForge's
            // ModConfigSpec.correct() calls the value spec's validator with a *null* for any key the config file
            // on disk does not have yet — that is how it decides to insert the default. defineInList's validator
            // is `acceptableValues::contains`, and List.of's contains(null) throws NPE, so a world whose
            // vstorage-server.toml was written before this section existed crashed the server on load with an
            // NPE in the tick loop, naming nothing of ours. A null-tolerant predicate is the fix, and asking the
            // enum rather than a hand-written list of names means adding a rounding mode cannot make the config
            // reject its own default.
            this.salvageRounding = builder
                    .comment("How a fractional return becomes a whole item: floor, round or ceil.")
                    .define("rounding", "floor", value -> value instanceof String name && Rounding.isName(name));

            this.returnTemplates = builder
                    .comment("Whether an armour trim's smithing template comes back. Off by default because",
                            "templates are duplicable in vanilla; the trim material itself always returns in",
                            "full either way.")
                    .define("returnTemplates", false);

            this.salvageAutomation = builder
                    .comment("Whether a Salvage Bench may act as a network node and scrap items with nobody",
                              "watching. Each bench stays off until explicitly enabled; an allow list needs",
                              "entries. Enchanted loot needs that bench's Grind option and a linked grindstone.",
                              "Renamed, trimmed, undamaged, protected and reserved items remain safe.")
                    // Explicit for the same reason, and here it collides with a *section* rather than with
                    // another value: the node settings live under a section also called "automation".
                    .translation("vstorage.configuration.salvageBench.automation")
                    .define("automation", true);

            this.salvageThreshold = builder
                    .comment("Durability percentage below which automation may scrap an item. Ignored by manual",
                            "salvage, which is always the player's own decision.")
                    .defineInRange("automationThreshold", 10, 1, 100);

            builder.pop();

            builder.comment(
                            "Wireless access (OVERVIEW section 4.11). Three tiers, no energy: you pay in build",
                            "cost. Each tier is its own switch so a pack can cap wireless wherever it likes",
                            "without losing the tiers below it, and turning all three off makes the Wireless",
                            "Terminal a link that never connects rather than an item that half works.")
                    .push("wireless");

            this.wirelessLocal = builder
                    .comment("Whether a Resonator grants wireless range within its radius, same dimension.")
                    .define("local", true);

            this.wirelessUnlimited = builder
                    .comment("Whether a Beacon Uplink beside an active full-pyramid beacon grants range across",
                            "the whole dimension.")
                    .define("unlimited", true);

            this.wirelessCrossDimension = builder
                    .comment("Whether an Echo Anchor lets an uplinked network be reached from any dimension.")
                    .define("crossDimension", true);

            this.resonatorRadius = builder
                    .comment("A Resonator's radius in blocks, measured as a sphere from the block. Several",
                            "Resonators on one network simply cover more ground; they do not add up.")
                    .defineInRange("resonatorRadius", 32, 1, 256);

            this.uplinkRadius = builder
                    .comment("How far a Beacon Uplink may stand from its beacon, in blocks. The beacon still",
                            "has to be a full four-layer pyramid with a clear view of the sky.")
                    .defineInRange("uplinkRadius", 16, 1, 64);

            this.uplinkCheckInterval = builder
                    .comment("Ticks between re-checks that an uplink's beacon is still standing. Each check",
                            "reads the beacon's pyramid once, so this is the only recurring cost wireless has;",
                            "100 ticks is five seconds, which is faster than anyone can walk out of a base.")
                    .defineInRange("uplinkCheckInterval", 100, 20, 12000);

            builder.pop();

            builder.comment(
                            "Remote workstations (OVERVIEW section 4.10). A Tool Link adopts exactly one",
                            "adjacent block that has a screen, and every terminal on the network can open it.",
                            "The rule is open-ended on purpose: modded workstations work with no patch from us,",
                            "and the vstorage:unlinkable_stations block tag is the exception list.")
                    .push("toolLink");

            this.maxToolLinksPerNetwork = builder
                    .comment("How many Tool Links one network may carry before placing another warns. Soft: it",
                            "warns and keeps working, because a refused placement would leave a player holding",
                            "a block that does nothing for no stated reason.")
                    .defineInRange("maxToolLinksPerNetwork", 12, 1, 4_096);

            this.xpBankCap = builder
                    .comment("How much experience one Tool Link banks before it stops taking more. A remote",
                            "grindstone cannot throw orbs at a player who is not there, so it banks them and the",
                            "station's screen grows a Claim XP button. 1395 is levels 0 to 30 exactly, so a full",
                            "enchantment's worth always fits.")
                    .defineInRange("xpBankCap", 1_395, 0, 100_000);

            this.feedInterval = builder
                    .comment("Ticks between feeding passes for one Tool Link with a feed filter. A furnace burns",
                            "for at least a hundred ticks a piece of fuel, so twenty is far faster than any",
                            "station consumes; a link with no feed filter does not run a pass at all.")
                    .defineInRange("feedInterval", 20, 1, 1_200);

            builder.pop();

            builder.comment(
                            "The diff-scan budget. The mod never traverses the network per tick; this section",
                            "bounds the one thing that does recur, namely noticing changes other mods and",
                            "players make to containers directly. The Diagnostics tab reports measured cost",
                            "against these numbers.")
                    .push("performance");

            this.scanInterval = builder
                    .comment("Ticks between diff scans of the same cluster. Clusters are staggered across",
                            "this window rather than all scanned on the same tick.")
                    .defineInRange("scanInterval", 20, 1, 1_200);

            this.maxScansPerTick = builder
                    .comment("Hard ceiling on cluster diff scans per tick. Reached only by very large",
                            "networks; excess clusters slip to the next tick instead of blowing the budget.")
                    .defineInRange("maxScansPerTick", 8, 1, 1_024);

            this.adaptiveBackOff = builder
                    .comment("Clusters that keep coming back unchanged are scanned progressively less often,",
                            "up to maxScanInterval. Any change resets them to scanInterval.")
                    .define("adaptiveBackOff", true);

            this.maxScanInterval = builder
                    .comment("Longest interval a backed-off cluster may reach. Ignored when adaptiveBackOff",
                            "is off.")
                    .defineInRange("maxScanInterval", 200, 1, 12_000);

            builder.pop();
        }

        /**
         * The back-off ceiling, never below {@link #scanInterval}: the two are separate config entries
         * and nothing stops an admin from setting the ceiling under the floor.
         */
        public int effectiveMaxScanInterval() {
            return Math.max(this.scanInterval.get(), this.maxScanInterval.get());
        }

        /**
         * The rounding mode, as the enum the arithmetic actually uses.
         *
         * <p>Stored as a string because {@link ModConfigSpec} has no enum-in-a-list form that survives an
         * unknown value gracefully, and an unreadable rounding mode should mean "floor" rather than a crash on
         * the first salvage.
         */
        public vstorage.salvage.Rounding salvageRoundingMode() {
            return vstorage.salvage.Rounding.byName(this.salvageRounding.get());
        }
    }
    /**
     * One player's screen habits (OVERVIEW §7).
     *
     * <p>Deliberately tiny, and it should stay tiny. Anything that changes what the network <em>does</em> belongs
     * in {@link Server} so that every player on a server sees the same rules; what belongs here is only what a
     * player would want set differently from the person next to them.
     */
    public static final class Client {
        /**
         * Whether opening a terminal puts the cursor in the search box (§7).
         *
         * <p>On by default, because the common reason to open a terminal is to look for something. Off matters
         * for anyone who reaches for the hotbar or the quick-deposit key first: an auto-focused box swallows
         * every keypress, including the space bar, which is exactly what quick deposit is bound to.
         */
        public final ModConfigSpec.BooleanValue searchAutoFocus;

        /**
         * Whether the terminal's search and the recipe viewer's search follow each other (§7, §9.3).
         *
         * <p>On by default: carrying "I was looking for redstone in JEI" into the terminal is most of why the
         * link exists. Off for players who use the two searches for different jobs at the same time, where a
         * box that rewrites itself from another screen is a box fighting you.
         */
        public final ModConfigSpec.BooleanValue jeiSearchSync;
        public final ModConfigSpec.EnumValue<vstorage.settings.SearchSyncMode> jeiSearchMode;

        /** Where a deliberate player-inventory shift-click goes while the backpack terminal is open. */
        public final ModConfigSpec.BooleanValue backpackShiftClickToNetwork;

        /** One client preference shared by every full terminal and backpack terminal (§7). */
        public final ModConfigSpec.ConfigValue<String> sortMode;
        public final ModConfigSpec.BooleanValue sortDescending;

        private Client(ModConfigSpec.Builder builder) {
            builder.push("terminal");

            this.searchAutoFocus = builder
                    .comment("Put the cursor in the terminal's search box when it opens.")
                    .define("searchAutoFocus", true);

            this.sortMode = builder
                    .comment("Terminal item order, shared across blocks, wireless keys and backpack terminals: NAME, COUNT or MOD.")
                    .define("sortMode", "NAME", value -> value instanceof String name
                            && java.util.Set.of("NAME", "COUNT", "MOD").contains(name));
            this.sortDescending = builder
                    .comment("Reverse the terminal item order. Saved together with the sort mode when its button changes.")
                    .define("sortDescending", false);

            this.jeiSearchSync = builder
                    .comment("Legacy search-sync enable flag, retained to preserve existing separate-search preferences."
                            + " The terminal's search-sync button updates this together with jeiSearchMode.")
                    .define("jeiSearchSync", true);

            this.jeiSearchMode = builder
                    .comment("Search-sync button mode: BOTH_WAYS, SEPARATE, TERMINAL_TO_JEI or JEI_TO_TERMINAL.")
                    .defineEnum("jeiSearchMode", vstorage.settings.SearchSyncMode.BOTH_WAYS);

            this.backpackShiftClickToNetwork = builder
                    .comment("Destination selected by the backpack terminal's B/S button for inventory shift-clicks."
                            + " True selects System; false selects Backpack. Changing this setting moves no items."
                            + " Refused System transfers stay in their original slot.")
                    .define("backpackShiftClickToNetwork", false);

            builder.pop();
        }

        public vstorage.settings.SearchSyncMode searchMode() {
            return this.jeiSearchSync.get() ? this.jeiSearchMode.get() : vstorage.settings.SearchSyncMode.SEPARATE;
        }

        public void cycleSearchMode() {
            var next = this.searchMode().next();
            this.jeiSearchMode.set(next);
            this.jeiSearchSync.set(next != vstorage.settings.SearchSyncMode.SEPARATE);
            CLIENT_SPEC.save();
        }

        public void saveSort(String mode, boolean descending) {
            this.sortMode.set(mode);
            this.sortDescending.set(descending);
            CLIENT_SPEC.save();
        }
    }
}
