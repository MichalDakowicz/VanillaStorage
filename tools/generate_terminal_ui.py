"""Render a vanilla-style terminal layout preview from the same dimensions as TerminalGeometry.

Run ``python tools/generate_terminal_ui.py`` from the project root. This is a design
preview, not a GUI texture: TerminalScreen draws its resizable cards with VSPanel and
Minecraft's slot sprite. Workstation icons represent the live Tool Link shortcuts.
"""

from __future__ import annotations

from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "docs/terminal-ui-preview.png"
MINECRAFT_JAR = ROOT / "build/moddev/artifacts/minecraft-patched-26.2.0.63-merged.jar"

# VSPanel's vanilla container palette. Keep these tied to VSPanel when changing art.
BACKGROUND = (198, 198, 198, 255)
HIGHLIGHT = (255, 255, 255, 255)
SHADOW = (85, 85, 85, 255)
BORDER = (55, 55, 55, 255)
INSET = (139, 139, 139, 255)
LABEL = (64, 64, 64, 255)
SELECT = (74, 110, 158, 255)
SLOT = (139, 139, 139, 255)
# VSPanel.PRESSED and PRESSED_WASH: the face of a chosen tile, and the darkening laid over its icon.
PRESSED = (164, 164, 164, 255)
PRESSED_WASH = (0, 0, 0, 64)

SCALE = 3
ROWS = 5
COLS = 9
CELL = 18
PANEL_LEFT = 31
GRID_LEFT = 38
GRID_TOP = 23
PANEL_WIDTH = 176
RIGHT_LEFT = 210
TILE = 18


def rectangle(draw: ImageDraw.ImageDraw, x: int, y: int, w: int, h: int, colour: tuple[int, ...]) -> None:
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=colour)


def panel(draw: ImageDraw.ImageDraw, x: int, y: int, w: int, h: int) -> None:
    rectangle(draw, x, y, w, h, BORDER)
    rectangle(draw, x + 1, y + 1, w - 2, h - 2, BACKGROUND)
    draw.line((x + 1, y + 1, x + w - 3, y + 1), fill=HIGHLIGHT)
    draw.line((x + 1, y + 1, x + 1, y + h - 3), fill=HIGHLIGHT)
    draw.line((x + 2, y + h - 2, x + w - 2, y + h - 2), fill=SHADOW)
    draw.line((x + w - 2, y + 2, x + w - 2, y + h - 2), fill=SHADOW)


def pressed(draw: ImageDraw.ImageDraw, x: int, y: int, w: int, h: int) -> None:
    """VSPanel.pressed: a darker face with the shadow on the top and left, for a chosen tile."""
    rectangle(draw, x, y, w, h, BORDER)
    rectangle(draw, x + 1, y + 1, w - 2, h - 2, PRESSED)
    draw.line((x + 1, y + 1, x + w - 2, y + 1), fill=SHADOW)
    draw.line((x + 1, y + 1, x + 1, y + h - 2), fill=SHADOW)


def inset(draw: ImageDraw.ImageDraw, x: int, y: int, w: int, h: int) -> None:
    rectangle(draw, x, y, w, h, INSET)
    draw.line((x, y, x + w - 1, y), fill=SHADOW)
    draw.line((x, y, x, y + h - 1), fill=SHADOW)
    draw.line((x, y + h - 1, x + w - 1, y + h - 1), fill=HIGHLIGHT)
    draw.line((x + w - 1, y, x + w - 1, y + h - 1), fill=HIGHLIGHT)


def slot(draw: ImageDraw.ImageDraw, x: int, y: int) -> None:
    rectangle(draw, x - 1, y - 1, 18, 18, SLOT)
    draw.line((x - 1, y - 1, x + 16, y - 1), fill=SHADOW)
    draw.line((x - 1, y - 1, x - 1, y + 16), fill=SHADOW)
    draw.line((x - 1, y + 16, x + 16, y + 16), fill=HIGHLIGHT)
    draw.line((x + 16, y - 1, x + 16, y + 16), fill=HIGHLIGHT)


class VanillaArt:
    """Read the local Minecraft jar so preview icons and letters look like the game."""

    def __init__(self) -> None:
        self.jar = ZipFile(MINECRAFT_JAR) if MINECRAFT_JAR.exists() else None
        self.font = None
        if self.jar:
            self.font = Image.open(BytesIO(self.jar.read("assets/minecraft/textures/font/ascii.png"))).convert("RGBA")

    def close(self) -> None:
        if self.jar:
            self.jar.close()

    def item(self, name: str) -> Image.Image | None:
        if not self.jar:
            return None
        block_faces = {
            "prismarine": "prismarine", "grass_block": "grass_block_top", "deepslate": "deepslate_top",
            "stone": "stone", "obsidian": "obsidian", "oak_log": "oak_log_top", "furnace": "furnace_front",
            "anvil": "anvil_top", "moss_block": "moss_block", "oak_planks": "oak_planks",
            "spruce_planks": "spruce_planks", "iron_block": "iron_block", "cobblestone": "cobblestone",
            "blackstone": "blackstone_top", "honey_block": "honey_block_top", "cyan_wool": "cyan_wool",
            "gray_wool": "gray_wool", "white_wool": "white_wool", "lime_wool": "lime_wool",
            "green_wool": "green_wool", "magenta_wool": "magenta_wool", "crafting_table": "crafting_table_top",
            "smithing_table": "smithing_table_top", "enchanting_table": "enchanting_table_top",
            "barrel": "barrel_top", "chest": "oak_planks", "torch": "torch", "gravel": "gravel",
            "dirt": "dirt", "rail": "rail",
        }
        folder = "block" if name in block_faces else "item"
        texture = block_faces.get(name, "compass_00" if name == "compass" else name)
        path = f"assets/minecraft/textures/{folder}/{texture}.png"
        try:
            return Image.open(BytesIO(self.jar.read(path))).convert("RGBA").resize((16, 16), Image.Resampling.NEAREST)
        except KeyError:
            return None

    def write(self, image: Image.Image, x: int, y: int, content: str, colour: tuple[int, ...] = LABEL) -> None:
        if self.font is None:
            ImageDraw.Draw(image).text((x, y), content, fill=colour)
            return
        for char in content:
            code = ord(char)
            if code >= 256:
                continue
            glyph = self.font.crop(((code % 16) * 8, (code // 16) * 8, (code % 16 + 1) * 8, (code // 16 + 1) * 8))
            alpha = glyph.getchannel("A")
            bbox = alpha.getbbox()
            width = max(3, bbox[2] if bbox else 3)
            tint = Image.new("RGBA", (8, 8), colour)
            image.paste(tint, (x, y), alpha)
            x += width + 1

    def count(self, image: Image.Image, x: int, y: int, content: str) -> None:
        """Vanilla-like compact item count, right-aligned inside a 16-pixel cell."""
        if self.font is None:
            return
        glyphs = []
        for char in content:
            code = ord(char)
            mask = self.font.crop(((code % 16) * 8, (code // 16) * 8, (code % 16 + 1) * 8, (code // 16 + 1) * 8)).getchannel("A")
            bounds = mask.getbbox()
            glyphs.append(mask.crop((0, 0, bounds[2] if bounds else 3, 8)).resize((max(2, (bounds[2] if bounds else 3) * 3 // 4), 6), Image.Resampling.NEAREST))
        width = sum(glyph.width + 1 for glyph in glyphs) - 1
        cursor = x + 16 - width
        for glyph in glyphs:
            image.paste((48, 48, 48, 255), (cursor + 1, y + 11), glyph)
            image.paste(HIGHLIGHT, (cursor, y + 10), glyph)
            cursor += glyph.width + 1


def place_item(image: Image.Image, art: VanillaArt, name: str, x: int, y: int) -> None:
    item = art.item(name)
    if item:
        image.alpha_composite(item, (x, y))
    else:
        # Missing local Minecraft jar still yields a readable layout preview.
        draw = ImageDraw.Draw(image)
        rectangle(draw, x + 2, y + 2, 12, 12, SELECT)
        art.write(image, x + 5, y + 4, name[:1].upper(), HIGHLIGHT)


def side_tab(image: Image.Image, art: "VanillaArt", x: int, y: int, name: str, chosen: bool) -> None:
    """VSPanel.sideTab with an icon: raised, or pressed with the icon darkened when it is the chosen one."""
    draw = ImageDraw.Draw(image)
    if chosen:
        pressed(draw, x, y, TILE, TILE)
    else:
        panel(draw, x, y, TILE, TILE)
    place_item(image, art, name, x + 1, y + 1)
    if chosen:
        image.alpha_composite(Image.new("RGBA", (TILE - 2, TILE - 2), PRESSED_WASH), (x + 1, y + 1))


def main() -> None:
    image = Image.new("RGBA", (228, 309), (27, 34, 31, 255))
    draw = ImageDraw.Draw(image)
    art = VanillaArt()
    try:
        # Network card: title/search, five-row storage grid, status, crafting section.
        panel(draw, PANEL_LEFT, 0, PANEL_WIDTH, 205)
        art.write(image, 36, 7, "Terminal")
        inset(draw, 101, 5, 100, 14)
        rectangle(draw, 102, 6, 98, 12, (169, 169, 178, 255))
        art.write(image, 105, 8, "Search...", HIGHLIGHT)
        inset(draw, 36, 21, 166, 94)

        items = [
            "coal", "ender_pearl", "iron_ingot", "redstone", "copper_ingot", "lapis_lazuli", "amethyst_shard", "diamond", "deepslate",
            "prismarine", "diamond", "diamond_chestplate", "diamond_leggings", "diamond_boots", "iron_pickaxe", "emerald", "enchanted_book", "obsidian",
            "oak_log", "stone", "furnace", "anvil", "glass", "gold_ingot", "grass_block", "cobblestone", "blackstone",
            "moss_block", "oak_planks", "spruce_planks", "iron_block", "torch", "glowstone_dust", "honey_block", "paper", "blue_dye",
            "cyan_wool", "gray_wool", "white_wool", "slime_ball", "lime_wool", "green_wool", "magenta_wool", "crafting_table", "netherite_ingot",
        ]
        counts = ["64", "8", "216", "1k", "216", "64", "16", "12", "64", "64", "16", "1", "1", "1", "1", "20", "1", "64", "72", "64", "8", "1", "3", "216", "72", "64", "64", "64", "64", "64", "64", "20", "16", "8", "64", "216", "64", "64", "64", "32", "64", "64", "64", "11", "16"]
        for index, item in enumerate(items):
            x = GRID_LEFT + index % COLS * CELL
            y = GRID_TOP + index // COLS * CELL
            slot(draw, x, y)
            place_item(image, art, item, x, y)
            if counts[index] != "1":
                art.count(image, x, y, counts[index])

        art.write(image, 38, 118, "45 / 128 types", LABEL)
        art.write(image, 156, 118, "BENCH", LABEL)
        art.write(image, 38, 129, "Crafting", LABEL)
        draw.line((81, 132, 199, 132), fill=(110, 110, 110, 255))
        inset(draw, 36, 140, 166, 58)
        for row in range(3):
            for col in range(3):
                x, y = 38 + col * CELL, 142 + row * CELL
                slot(draw, x, y)
        for name, col, row in (("iron_ingot", 1, 0), ("redstone", 1, 1), ("iron_ingot", 0, 2), ("diamond", 1, 2), ("iron_ingot", 2, 2)):
            place_item(image, art, name, 38 + col * CELL, 142 + row * CELL)
        panel(draw, 94, 151, 16, 16)
        art.write(image, 99, 155, "v")
        panel(draw, 94, 169, 16, 16)
        art.write(image, 99, 173, "x")
        draw.line((114, 170, 139, 170), fill=(96, 96, 104, 255), width=3)
        draw.polygon(((140, 165), (146, 171), (140, 176)), fill=(96, 96, 104, 255))
        slot(draw, 136, 160)
        place_item(image, art, "compass", 136, 160)
        # Grip lives in the mod card's corner, matching resize behavior.
        for offset in (0, 3, 6):
            draw.line((193 + offset, 198, 200, 191 + offset), fill=SHADOW)

        # Scrollbar's own card and Tool Link station shortcuts, exactly beside crafting.
        panel(draw, RIGHT_LEFT, 21, TILE, 94)
        inset(draw, 215, 23, 8, 90)
        panel(draw, 214, 28, 10, 20)
        # The chosen tab is pressed in; the Crafting tab is the chosen one while the 3x3 is showing.
        for index, station in enumerate(("crafting_table", "furnace", "smithing_table", "anvil")):
            side_tab(image, art, RIGHT_LEFT, 118 + index * 21, station, index == 0)

        # Left rail: help, sort, craft mode, quick deposit. Workstations are the tabs on the right now.
        for index, icon in enumerate(("?", "AZ", "C", ">")):
            x, y = 10, 23 + index * 21
            panel(draw, x, y, TILE, TILE)
            art.write(image, x + (3 if len(icon) == 2 else 6), y + 5, icon, LABEL)

        # Player card uses nine columns even when the storage grid is resized wider.
        panel(draw, PANEL_LEFT, 208, 176, 101)
        art.write(image, 36, 215, "Inventory")
        # Three keep-list controls on their own rail, clear of the Tool Link tabs.
        # Kept is pressed in: here armour and offhand are kept and the hotbar is not.
        for index, item in enumerate(("golden_helmet", "diamond_pickaxe", "torch")):
            side_tab(image, art, 210, 213 + index * 21, item, index != 1)
        inset(draw, 36, 225, 166, 58)
        inset(draw, 36, 281, 166, 22)
        for row in range(3):
            for col in range(9):
                slot(draw, 38 + col * CELL, 227 + row * CELL)
        for col in range(9):
            slot(draw, 38 + col * CELL, 285)
        place_item(image, art, "iron_pickaxe", 38, 285)

        panel(draw, 0, 208, 28, 100)
        inset(draw, 3, 211, 22, 94)
        for index, item in enumerate(("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "shield")):
            slot(draw, 6, 214 + index * CELL)
            place_item(image, art, item, 6, 214 + index * CELL)

        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        image.resize((image.width * SCALE, image.height * SCALE), Image.Resampling.NEAREST).save(OUTPUT)
    finally:
        art.close()


if __name__ == "__main__":
    main()
