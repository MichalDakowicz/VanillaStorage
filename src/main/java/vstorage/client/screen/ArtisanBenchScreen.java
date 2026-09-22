package vstorage.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import vstorage.block.entity.ArtisanBenchBlockEntity;
import vstorage.crafting.UpgradeSet;
import vstorage.registry.VSItems;
import vstorage.menu.ArtisanBenchMenu;

/**
 * The Artisan Bench's screen (OVERVIEW §4.6).
 *
 * <p>One slot per upgrade and a read-out of what they add up to. The read-out is the point: an upgrade's effect
 * is a number the player never otherwise sees — how deep the planner may go, how long a step takes — and a row
 * of unlabelled items says none of it. So the screen answers the four questions the upgrades decide, and says
 * plainly which ones are currently off.
 *
 * <p><b>Every empty slot draws a dim ghost of the upgrade it takes.</b> A typed slot the player cannot see the
 * type of is worse than an untyped one: they try, it is refused, and nothing explains why. The ghost is the
 * explanation, and it is the same picture as the item they are holding.
 */
public class ArtisanBenchScreen extends AbstractContainerScreen<ArtisanBenchMenu> {
    private static final int OK_COLOUR = 0xFF7BC46C;

    private static final int OFF_COLOUR = 0xFF9E9E9E;

    /** How much of the slot's colour a ghost keeps. The rest is painted back out. */
    private static final int GHOST_VEIL = 0xB4101216;

    /** How wide the state chip's column is, so four sentences start at the same x whatever their state says. */
    private static final int CHIP_WIDTH = 26;

    public ArtisanBenchScreen(ArtisanBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ArtisanBenchMenu.IMAGE_WIDTH, ArtisanBenchMenu.IMAGE_HEIGHT);
        this.titleLabelX = ArtisanBenchMenu.CARD_PAD;
        this.titleLabelY = ArtisanBenchMenu.CARD_PAD;
        this.inventoryLabelY = ArtisanBenchMenu.INVENTORY_TOP - 11;
    }

    @Override
    protected void init() {
        super.init();
        // §11 — "every screen has a '?' that opens the relevant page". The bench's page is the planner's.
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, "crafting"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, ArtisanBenchMenu.CARD_HEIGHT);
        // The four effects sit in a well of their own. Four bare sentences on the panel read as a paragraph,
        // and a paragraph is not something a player scans for one answer.
        VSPanel.inset(
                graphics,
                this.leftPos + ArtisanBenchMenu.CARD_PAD,
                this.topPos + ArtisanBenchMenu.EFFECTS_TOP,
                this.imageWidth - ArtisanBenchMenu.CARD_PAD * 2,
                ArtisanBenchMenu.EFFECTS_HEIGHT);
        InventoryCard.draw(
                graphics,
                this.font,
                this.playerInventoryTitle,
                this.leftPos,
                this.topPos + ArtisanBenchMenu.CARD_HEIGHT + vstorage.settings.TerminalGeometry.GAP,
                ArtisanBenchMenu.CARD_PAD);
        for (Slot slot : this.menu.slots) {
            VSPanel.slot(graphics, this.leftPos + slot.x, this.topPos + slot.y);
        }
        this.drawGhosts(graphics);
    }

    /**
     * Draws the upgrade each empty slot is for, dimmed.
     *
     * <p>Under the slot contents rather than over them, so a slot that has been filled shows the real item and
     * nothing else. The veil is a flat fill rather than an alpha on the item: item rendering here has no
     * per-draw tint to set, and a translucent rectangle over the sprite reads as "not there yet" perfectly well.
     */
    private void drawGhosts(GuiGraphicsExtractor graphics) {
        for (int slot = 0; slot < ArtisanBenchBlockEntity.SLOTS; slot++) {
            if (!this.menu.slots.get(this.menu.slots.size() - ArtisanBenchBlockEntity.SLOTS + slot)
                    .getItem()
                    .isEmpty()) {
                continue;
            }
            int x = this.leftPos + ArtisanBenchMenu.SLOTS_LEFT + slot * 18 + 1;
            int y = this.topPos + ArtisanBenchMenu.SLOTS_TOP + 1;
            graphics.item(
                    new ItemStack(VSItems.upgrade(ArtisanBenchBlockEntity.upgradeForSlot(slot)).get()), x, y);
            graphics.fill(x, y, x + 16, y + 16, GHOST_VEIL);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, VSPanel.LABEL, false);

        UpgradeSet upgrades = this.menu.upgrades();

        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.bench.slots"),
                ArtisanBenchMenu.CARD_PAD,
                ArtisanBenchMenu.SLOTS_TOP - 12,
                VSPanel.LABEL,
                false);

        // Depth first, because it is the one that changes what the planner can do at all rather than how fast
        // it does it: without a Sub-recipe Upgrade the bench crafts one step and says what is missing.
        int depth = upgrades.maxDepth(16);
        this.effect(
                graphics,
                0,
                Component.literal(depth > 1 ? "\u00d7" + depth : "\u00d71"),
                depth > 1
                        ? Component.translatable("gui.vstorage.bench.depth", depth)
                        : Component.translatable("gui.vstorage.bench.depth_one"),
                depth > 1 ? OK_COLOUR : OFF_COLOUR);

        this.effect(
                graphics,
                1,
                Component.literal(upgrades.stepTicks() + "t"),
                Component.translatable("gui.vstorage.bench.step", upgrades.stepTicks()),
                upgrades.stepTicks() < 20 ? OK_COLOUR : OFF_COLOUR);

        this.effect(
                graphics,
                2,
                Component.translatable(
                        upgrades.substitutes() ? "gui.vstorage.bench.on" : "gui.vstorage.bench.off"),
                Component.translatable(
                        upgrades.substitutes()
                                ? "gui.vstorage.bench.substitute_on"
                                : "gui.vstorage.bench.substitute_off"),
                upgrades.substitutes() ? OK_COLOUR : OFF_COLOUR);

        this.effect(
                graphics,
                3,
                Component.translatable(
                        upgrades.queuesJobs() ? "gui.vstorage.bench.on" : "gui.vstorage.bench.off"),
                Component.translatable(
                        upgrades.queuesJobs() ? "gui.vstorage.bench.bulk_on" : "gui.vstorage.bench.bulk_off"),
                upgrades.queuesJobs() ? OK_COLOUR : OFF_COLOUR);

        // §4.6 — what this bench is doing right now. A bench with six jobs running looked exactly like an idle
        // one on its own screen, which is the one screen a player opens to ask.
        int jobs = this.menu.jobs();
        graphics.text(
                this.font,
                jobs > 0
                        ? Component.translatable("gui.vstorage.bench.queue", jobs)
                        : Component.translatable("gui.vstorage.bench.queue_idle"),
                ArtisanBenchMenu.CARD_PAD,
                ArtisanBenchMenu.QUEUE_Y,
                jobs > 0 ? OK_COLOUR : VSPanel.TEXT_DIM,
                false);
    }

    /**
     * One effect row: a state chip, then the sentence that explains it.
     *
     * <p>Both, rather than one or the other. The chip is what makes four rows scannable — the answer is always
     * in the same column — and the sentence is what makes the answer mean something, because "×4" says nothing
     * about recipe depth to somebody who has not read §4.6.
     *
     * <p>The maximum depth shown is the hard cap rather than the server's configured value: the client is not
     * told the server config (§13.6 keeps it server-side), and "up to 16" overstating a server set to 6 is a
     * smaller lie than a number the client invented.
     */
    private void effect(
            GuiGraphicsExtractor graphics, int index, Component chip, Component sentence, int colour) {
        int y = ArtisanBenchMenu.EFFECTS_TOP + 3 + index * ArtisanBenchMenu.EFFECT_ROW_HEIGHT;
        int left = ArtisanBenchMenu.CARD_PAD + 3;
        graphics.text(this.font, chip, left, y, colour, false);
        graphics.text(
                this.font,
                VSPanel.clip(
                        this.font,
                        sentence,
                        this.imageWidth - ArtisanBenchMenu.CARD_PAD * 2 - CHIP_WIDTH - 8),
                left + CHIP_WIDTH,
                y,
                VSPanel.TEXT_DIM,
                false);
    }
}
