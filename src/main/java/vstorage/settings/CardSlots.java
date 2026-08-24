package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The several setups one Config Card carries, and which of them is live (OVERVIEW §4.7).
 *
 * <p>Round 4 asked for this: <i>"config card should store a couple configs taht are interchangable with shift
 * scroll and a menu that opens on item use"</i>. A card used to hold exactly one {@link NodeSettings}, which
 * meant a base with an import filter, an export filter and a stock list needed three cards and a way to tell them
 * apart in a hotbar. Four slots is the "couple": enough for the three node roles plus a spare, few enough that
 * shift-scrolling through them is one flick rather than a menu you have to read.
 *
 * <p><b>Blank slots are real and stay real.</b> The list is always {@link #SLOTS} long, with {@code null}
 * standing for "nothing written here yet", so slot 3 does not become slot 2 when slot 2 is cleared. A card whose
 * slots renumbered themselves would be a card you could not learn the shape of, and learning its shape is the
 * whole reason to have four rather than one.
 *
 * <p>Minecraft is here only for the codecs, which {@link NodeSettings} already needs; the rest is a list and an
 * index.
 */
public record CardSlots(List<NodeSettings> configs, int selected) {
    /** How many setups one card holds. */
    public static final int SLOTS = 4;

    public static final CardSlots EMPTY = new CardSlots(blank(), 0);

    /**
     * One written slot: which slot, and what is in it.
     *
     * <p>The saved form is <b>sparse</b> — a list of these rather than a positional list with holes in it. There
     * is no codec for "a list that may contain nothing at this index", and inventing a sentinel
     * {@link NodeSettings} to mean blank would be indistinguishable from a slot somebody deliberately left at
     * the defaults. Naming the slot makes the empties simply absent.
     */
    private record Entry(int slot, NodeSettings config) {}

    private static final Codec<Entry> ENTRY_CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.intRange(0, SLOTS - 1).fieldOf("slot").forGetter(Entry::slot),
                    NodeSettings.CODEC.fieldOf("config").forGetter(Entry::config))
            .apply(instance, Entry::new));

    public static final Codec<CardSlots> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    ENTRY_CODEC
                            .listOf()
                            .optionalFieldOf("configs", List.of())
                            .xmap(CardSlots::fromEntries, CardSlots::toEntries)
                            .forGetter(CardSlots::configs),
                    Codec.INT.optionalFieldOf("selected", 0).forGetter(CardSlots::selected))
            .apply(instance, CardSlots::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, CardSlots> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(NodeSettings.STREAM_CODEC)
                    .apply(ByteBufCodecs.list(SLOTS))
                    .map(CardSlots::fromOptionals, CardSlots::toOptionals),
            CardSlots::configs,
            ByteBufCodecs.VAR_INT,
            CardSlots::selected,
            CardSlots::new);

    /**
     * Normalised on construction, exactly as {@link NodeSettings} clamps its stock amount and for the same
     * reason: the value arrives from a client packet and from a card written by an older version, so every later
     * reader should be able to trust that the list is {@link #SLOTS} long and the index points inside it.
     */
    public CardSlots {
        List<NodeSettings> padded = new ArrayList<>(SLOTS);
        for (int slot = 0; slot < SLOTS; slot++) {
            padded.add(slot < configs.size() ? configs.get(slot) : null);
        }
        // List.copyOf is normally the right defensive copy, but it deliberately rejects null entries. Here null
        // is the saved spelling of a blank slot (§4.7), not an accidental value, so preserve the holes while
        // still making the list immutable. The first version used List.copyOf and made CardSlots.EMPTY throw
        // during class initialisation — the card could compile perfectly yet no blank card could ever exist.
        configs = java.util.Collections.unmodifiableList(new ArrayList<>(padded));
        selected = Math.floorMod(selected, SLOTS);
    }

    /** A card that has never been written. */
    private static List<NodeSettings> blank() {
        List<NodeSettings> configs = new ArrayList<>(SLOTS);
        for (int slot = 0; slot < SLOTS; slot++) {
            configs.add(null);
        }
        return configs;
    }

    /** The setup in the live slot, or {@code null} when that slot is blank. */
    public NodeSettings active() {
        return this.configs.get(this.selected);
    }

    /** The same card with {@code settings} written into the live slot. */
    public CardSlots withActive(NodeSettings settings) {
        List<NodeSettings> configs = new ArrayList<>(this.configs);
        configs.set(this.selected, settings);
        return new CardSlots(configs, this.selected);
    }

    /** The same card with a different slot live. Wraps, because four slots is a ring rather than a scale. */
    public CardSlots withSelected(int selected) {
        return new CardSlots(this.configs, selected);
    }

    /** How many slots have something in them, for the tooltip. */
    public int written() {
        int count = 0;
        for (NodeSettings settings : this.configs) {
            if (settings != null) {
                count++;
            }
        }
        return count;
    }

    /**
     * A card carrying one legacy setup, for reading a card written before this record existed.
     *
     * <p>Into slot 0 and selected, so a card in a chest keeps doing exactly what it did — which is the whole
     * requirement of a migration nobody asked for.
     */
    public static CardSlots ofLegacy(NodeSettings settings) {
        List<NodeSettings> configs = blank();
        configs.set(0, settings);
        return new CardSlots(configs, 0);
    }

    private static List<NodeSettings> fromEntries(List<Entry> entries) {
        List<NodeSettings> configs = blank();
        for (Entry entry : entries) {
            if (entry.slot() >= 0 && entry.slot() < SLOTS) {
                configs.set(entry.slot(), entry.config());
            }
        }
        return configs;
    }

    private static List<Entry> toEntries(List<NodeSettings> configs) {
        List<Entry> entries = new ArrayList<>(SLOTS);
        for (int slot = 0; slot < configs.size(); slot++) {
            NodeSettings settings = configs.get(slot);
            if (settings != null) {
                entries.add(new Entry(slot, settings));
            }
        }
        return entries;
    }

    private static List<NodeSettings> fromOptionals(List<java.util.Optional<NodeSettings>> optionals) {
        List<NodeSettings> configs = new ArrayList<>(optionals.size());
        for (java.util.Optional<NodeSettings> optional : optionals) {
            configs.add(optional.orElse(null));
        }
        return configs;
    }

    private static List<java.util.Optional<NodeSettings>> toOptionals(List<NodeSettings> configs) {
        List<java.util.Optional<NodeSettings>> optionals = new ArrayList<>(configs.size());
        for (NodeSettings settings : configs) {
            optionals.add(java.util.Optional.ofNullable(settings));
        }
        return optionals;
    }
}
