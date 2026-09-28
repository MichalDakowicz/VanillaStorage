"""Write the Backpack Dock's model and its three sprites from the user's Blockbench file (OVERVIEW §4.9).

    python tools/generate_dock.py

Reads ``models/tinted_backpack_dock.bbmodel``, writes ``models/block/vs_dock.json`` and ``block/dock/{rim,leather,
connector}.png``, then prints the collision boxes ``DockGeometry`` holds. ``DockGeometryTest`` reads the written model back and fails the build if
the two ever disagree, which is the exact bug this script was written to end: the block's shape was left over from the
old bracket — a full sixteen-pixel plate on the side the new model is open — so the outline stood a block's depth off
the model, the wrong size, and the model's real back wall could be walked through.

**Turned half a turn.** The Blockbench model has its back wall at the model's north (``z = 0.5..2.5``) and its low
front ledge at the south. Every oriented block in the mod has its front on the model's north, because that is the
face the blockstate's rotation aims at the player who placed it and the face the inventory icon shows (VSModels): as
drawn, a placed dock turned its back wall to the player and hid the pack behind it, and its icon was the back of a
wall. Rotating the geometry here, rather than dispatching the blockstate differently, keeps the dock on the same
convention as everything else and keeps the Blockbench file as the user drew it.

**The materials are the recipe's** (docs/BALANCE-SHEET.md, "Backpack Dock"): copper for the frame, leather for the
lining, iron for the centre. Every face samples its texture at its own position, as the cables do, so the sprites
are laid out for position rather than carrying UVs:

* **copper** — the walls' outer faces and the floor plate: the borderless base-coat field, tinted, so it is the same
  copper as every other block (the dock takes the undyed tint and no dye, VSColors);
* **the copper rim** — the top of every wall piece: the base coat's lit lip, the same raised-edge language as a
  cable's collar, so the stepped top of the model reads as edges rather than as more wall;
* **leather** — the tray the pack sits in: the floor's top and the inner faces of the three walls, with one stitched
  seam that rings the tray (``leather`` below);
* **iron** — ``HOPPING_PART``, the raised square in the middle of the floor, drawn as a hopper's head: the connector
  the pack sits on, untinted, in vanilla's own hopper palette.

Faces that can never be seen — a wall piece's underside sitting on the floor — are left out.
"""

from __future__ import annotations

import json
import random
from pathlib import Path

from generate_base_coat import BASE
from generate_cable_models import render
from vs_art import LEATHER, Sprite, hexa

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "models/tinted_backpack_dock.bbmodel"
OUTPUT = ROOT / "src/main/resources/assets/vstorage/models/block/vs_dock.json"

CONNECTOR = "HOPPING_PART"

TEXTURES = {
    "particle": "#base",
    "copper": "vstorage:block/base/interior",
    "rim": "vstorage:block/dock/rim",
    "leather": "vstorage:block/dock/leather",
    "iron": "vstorage:block/dock/connector",
}

# Half a turn about the vertical axis: every face swaps with its opposite, except up and down.
TURNED = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "up", "down": "down"}

# Which way each inner face of the tray points, after the turn: the walls are the outermost 2.5 pixels, so a wall's
# inner face is the one facing the middle of the block.
INWARD = {"north": lambda lo, hi: lo[2] >= 13.5, "south": lambda lo, hi: hi[2] <= 2.5,
          "east": lambda lo, hi: hi[0] <= 2.5, "west": lambda lo, hi: lo[0] >= 13.5}


def face(texture: str, tint: bool, cullface: str | None = None) -> dict:
    out: dict = {"texture": texture}
    if cullface:
        out["cullface"] = cullface
    if tint:
        out["tintindex"] = 0
    return out


def turned_box(element: dict) -> tuple[list[float], list[float]]:
    (x0, y0, z0), (x1, y1, z1) = element["from"], element["to"]
    return [16 - x1, y0, 16 - z1], [16 - x0, y1, 16 - z0]


def element_faces(name: str, lo: list[float], hi: list[float], source_faces: dict) -> dict:
    faces = {}
    on_floor = lo[1] == 0
    for source_name in source_faces:
        side = TURNED[source_name]
        if name == CONNECTOR:
            faces[side] = face("#iron", tint=False, cullface="down" if side == "down" else None)
        elif side == "down":
            if on_floor:
                faces[side] = face("#copper", tint=True, cullface="down")
            # A wall piece's underside sits on the floor plate and is never seen.
        elif side == "up":
            faces[side] = face("#leather" if on_floor else "#rim", tint=not on_floor)
        elif not on_floor and INWARD[side](lo, hi):
            faces[side] = face("#leather", tint=False)
        else:
            faces[side] = face("#copper", tint=True)
    return faces


def build() -> tuple[dict, list[tuple[list[float], list[float]]]]:
    source = json.loads(SOURCE.read_text(encoding="utf-8"))
    elements = []
    boxes = []
    for element in source["elements"]:
        lo, hi = turned_box(element)
        faces = element_faces(element.get("name", ""), lo, hi, element["faces"])
        # Keep the house order: down, up, north, south, west, east.
        ordered = {side: faces[side] for side in ("down", "up", "north", "south", "west", "east") if side in faces}
        elements.append({"from": lo, "to": hi, "faces": ordered})
        boxes.append((lo, hi))
    return {"parent": "block/block", "textures": TEXTURES, "elements": elements}, boxes


def java_boxes(boxes: list[tuple[list[float], list[float]]]) -> str:
    def number(value: float) -> str:
        return str(int(value)) if float(value).is_integer() else repr(float(value))
    return "\n".join(
        "            {" + ", ".join(number(v) for v in lo + hi) + "}," for lo, hi in boxes)


# ---------------------------------------------------------------------------------------------------------------
# The sprites.
# ---------------------------------------------------------------------------------------------------------------

# Vanilla's hopper, read off hopper_top/outside/inside.png: the iron the user asked the connector to look like. Taken
# as colours rather than as the textures themselves, because the connector's top is four pixels square and a hopper's
# own sprite only makes sense at sixteen.
HOPPER = [hexa("#27272b"), hexa("#2d2d32"), hexa("#343438"), hexa("#3f3e42"), hexa("#494848"), hexa("#4f4f4f"),
          hexa("#595858"), hexa("#676161")]


def rim() -> Sprite:
    """The top of every wall piece: the base coat's lit lip, one colour, tinted to copper like the rest of the frame."""
    return Sprite(fill=BASE[10])


def leather() -> Sprite:
    """The tray's lining, with one stitched seam round it.

    Every face samples this at its own position, so the seam is laid where the positions line up: rows and columns 3
    and 12 are half a pixel in from the walls on the floor, half a pixel from the corners on the back wall's and side
    walls' inner faces, and three pixels above the floor on all three — one ring of stitching round the tray and a
    seam down each corner, from one picture. The grain is two leather tones with a few scuffs, on a fixed seed so a
    rerun changes nothing.
    """
    rng = random.Random(9)
    s = Sprite()
    for y in range(16):
        for x in range(16):
            roll = rng.random()
            tone = 2 if roll < 0.12 else 4 if roll > 0.9 else 3
            s.px(x, y, LEATHER[tone])
    # The thread is a light leather rather than a pale linen: at a sixteenth of a block a linen stitch is the
    # brightest thing in the tray, and the pack is what should be.
    thread = LEATHER[5]
    for i in range(3, 13):
        if i % 2 == 1:
            for x, y in ((i, 3), (i, 12), (3, i), (12, i)):
                s.px(x, y, thread)
    return s


def connector() -> Sprite:
    """The hopper head in the middle of the floor: the iron the pack sits on and the network reaches through.

    Its top is four pixels square at 6..10 and sees texels 6..9: a one-pixel rim, lit on the top and left and in
    shadow on the bottom and right, round a two-pixel mouth that is darkest where the rim shades it — a hopper's top
    seen from far enough away that the funnel is one pixel deep. Its sides are 0.15 of a pixel above the leather and
    see the bottom rows, which are the hopper's dark lower band.
    """
    s = Sprite(fill=HOPPER[4])
    for y in (14, 15):
        s.hline(0, 15, y, HOPPER[2] if y == 15 else HOPPER[3])
    s.hline(6, 9, 6, HOPPER[6])
    s.vline(6, 6, 9, HOPPER[6])
    s.px(6, 6, HOPPER[7])
    s.hline(7, 9, 9, HOPPER[3])
    s.vline(9, 7, 9, HOPPER[3])
    s.px(7, 7, HOPPER[0])
    s.px(8, 7, HOPPER[0])
    s.px(7, 8, HOPPER[0])
    s.px(8, 8, HOPPER[1])
    return s


def main() -> None:
    rim().save("block/dock/rim.png")
    leather().save("block/dock/leather.png")
    connector().save("block/dock/connector.png")
    model, boxes = build()
    OUTPUT.write_text(render(model), encoding="utf-8", newline="\n")
    print(f"wrote {OUTPUT.relative_to(ROOT)} ({len(boxes)} elements); DockGeometry.BOXES:")
    print(java_boxes(boxes))


if __name__ == "__main__":
    main()
