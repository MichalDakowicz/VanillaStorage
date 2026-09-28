"""Write the cable model templates (OVERVIEW §4.16).

    python tools/generate_cable_models.py

Writes ``models/block/vs_cable.json``, ``vs_cable_faced.json``, ``vs_cable_faced_all.json``,
``vs_cable_item_faced.json`` and ``cable_item.json``. The geometry is the user's Blockbench models in ``models/``
(``pipe_core``, ``pipe_arm``, ``pipe_arm_connecting``), written out for all six directions.

**Generated, where every other template is hand-written, because a cable's model is the only one that has to say the
same thing six times.** A block model carries every variant of every side at once — the core's six faces, six arms,
six collars and, on a cable with a role, the role bands — and a placed cable keeps what each side needs
(``client.render.FaceOverlayPart``, ``cosmetic.CableLook``). That is twenty-odd elements whose coordinates are one
rule turned six ways, and a hand-typed copy is where one of the six ends up a pixel off.

**No face has UVs of its own.** Every face samples its texture at its own position in the block, which is what makes
a run of cables read as one line: an arm ending at x=16 and the next block's arm starting at x=0 sample u=0 and u=16
of the borderless field, which tiles, so there is no seam and no frame line at the boundary. The port and collar
collar and band sprites (``generate_base_coat.py``, ``generate_overlays.py``) are laid out for exactly that sampling. The Blockbench files' own UVs were
auto-UV output with no texture attached, so they carried no intent to preserve.

**Two changes from the Blockbench geometry, both deliberate:**

* ``pipe_arm_connecting`` stops at 15.75. Two of those meeting leave a half-pixel slot between two cables that you
  can see through at a glancing angle, so the plain arm runs to the block edge, as the arm it replaces always did.
* ``pipe_arm`` is an arm to 14.75 and a flange from 14.75 to 16. Here the collar is laid *over* a full-length arm
  instead, so the two arm variants are one arm and the collar is a separate part that is either drawn or not. The
  arm's last 1.25 pixels are inside the collar, where nobody can see them; what is visible is the same model.

Neither arm has an end face. Into another cable it is buried against that cable's own arm; into anything else the
collar's open face covers it — that face is where the dark mouth is — and a second square on the same plane would
z-fight with it.

**The role band** is the pipe's type on the arm's last two pixels before the collar (12.75..14.75), where the user
asked for it. It is a skin 0.03 of a texel proud of the arm, the same inflation the role overlays use to clear the
base coat, and it is drawn only with the collar. A Link or Tool Cable has one per arm; an Import, Export or Stock Cable
has one on its front arm only, the one that reaches its container, so the band also says which way it points.
"""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MODELS = ROOT / "src/main/resources/assets/vstorage/models/block"

CORE_MIN, CORE_MAX = 5, 11
COLLAR_MIN, COLLAR_MAX = 4.5, 11.5
COLLAR_DEPTH = 1.25
BAND_LENGTH = 2
# The overlays' inflation (VSModels): enough to clear the arm it is drawn over, too little to see.
INFLATE = 0.03

PIPE = "vstorage:block/base/interior"
COLLAR = "vstorage:block/cable/collar"

# Axis index and sign for each direction; the order is the one a model file lists its faces in.
DIRECTIONS = {
    "down": (1, -1),
    "up": (1, 1),
    "north": (2, -1),
    "south": (2, 1),
    "west": (0, -1),
    "east": (0, 1),
}


def face(texture: str, cullface: str | None = None, tint: bool = True, uv: list[float] | None = None) -> dict:
    out: dict = {}
    if uv is not None:
        out["uv"] = uv
    out["texture"] = texture
    if cullface is not None:
        out["cullface"] = cullface
    if tint:
        out["tintindex"] = 0
    return out


def box(lo: list[float], hi: list[float], faces: dict) -> dict:
    return {"from": lo, "to": hi, "faces": faces}


def along(direction: str, near: float, far: float, lo: float, hi: float) -> tuple[list[float], list[float]]:
    """A box reaching from ``near`` to ``far`` along the direction's axis and ``lo..hi`` across it."""
    axis, sign = DIRECTIONS[direction]
    a, b = (16 - far, 16 - near) if sign < 0 else (near, far)
    start = [lo, lo, lo]
    end = [hi, hi, hi]
    start[axis], end[axis] = a, b
    return start, end


def sides(direction: str) -> list[str]:
    axis, _ = DIRECTIONS[direction]
    return [name for name, (other, _) in DIRECTIONS.items() if other != axis]


def core() -> list[dict]:
    """The core. The filter drops a face wherever an arm covers it."""
    lo, hi = [CORE_MIN] * 3, [CORE_MAX] * 3
    return [box(lo, hi, {name: face("#pipe") for name in DIRECTIONS})]


def arms() -> list[dict]:
    out = []
    for direction in DIRECTIONS:
        lo, hi = along(direction, CORE_MAX, 16, CORE_MIN, CORE_MAX)
        out.append(box(lo, hi, {name: face("#pipe") for name in sides(direction)}))
    return out


def collars() -> list[dict]:
    out = []
    for direction in DIRECTIONS:
        lo, hi = along(direction, 16 - COLLAR_DEPTH, 16, COLLAR_MIN, COLLAR_MAX)
        faces = {name: face("#collar") for name in DIRECTIONS}
        # The open face, against the neighbour, is the dark mouth — and the only face a full neighbour can hide.
        faces[direction] = face("#collar", cullface=direction)
        out.append(box(lo, hi, faces))
    return out


def bands(directions: list[str]) -> list[dict]:
    """The role's colour on the arm's last two pixels before the collar, untinted like every role mark."""
    out = []
    far = 16 - COLLAR_DEPTH
    for direction in directions:
        lo, hi = along(direction, far - BAND_LENGTH, far, CORE_MIN - INFLATE, CORE_MAX + INFLATE)
        out.append(box(lo, hi, {name: face("#band", tint=False) for name in sides(direction)}))
    return out


def overlay(faces: list[str], uv: list[float] | None = None) -> dict:
    """The role mark on the core, inflated 0.03 of a texel so it never z-fights the base coat (VSModels)."""
    return box([4.97, 4.97, 4.97], [11.03, 11.03, 11.03],
               {name: face("#overlay", tint=False, uv=uv) for name in faces})


def straight() -> dict:
    """The inventory segment: north to south through the core, the collar's dark mouth at both ends."""
    return box([5, 5, 0], [11, 11, 16], {
        name: face("#collar" if name in ("north", "south") else "#pipe") for name in DIRECTIONS
    })


TEXTURES = {"particle": "#base", "pipe": PIPE, "collar": COLLAR}


def block_template(overlay_faces: list[str] | None, band_arms: list[str]) -> dict:
    elements = core() + arms() + collars() + bands(band_arms)
    if overlay_faces:
        elements.append(overlay(overlay_faces))
    return {"parent": "block/block", "textures": dict(TEXTURES), "elements": elements}


def item_template(faced: bool) -> dict:
    textures = {"particle": "#base", "pipe": PIPE, "collar": COLLAR}
    if not faced:
        # The plain Cable's icon is a model of its own rather than a template, so it names its base coat itself.
        textures = {"particle": "vstorage:block/base", "base": "vstorage:block/base", "pipe": PIPE, "collar": COLLAR}
    elements = [straight()]
    if faced:
        elements.append(overlay(list(DIRECTIONS), uv=[5, 5, 11, 11]))
    return {"parent": "block/block", "textures": textures, "elements": elements}


# ---------------------------------------------------------------------------------------------------------------
# The house format: two-space indent, one face per line.
# ---------------------------------------------------------------------------------------------------------------

def _inline(value) -> str:
    if isinstance(value, dict):
        return "{ " + ", ".join(f"{json.dumps(k)}: {_inline(v)}" for k, v in value.items()) + " }"
    if isinstance(value, list):
        return "[" + ", ".join(_inline(v) for v in value) + "]"
    if isinstance(value, float) and value.is_integer():
        return str(int(value))
    return json.dumps(value)


def render(model: dict) -> str:
    lines = ["{", f'  "parent": {json.dumps(model["parent"])},', '  "textures": {']
    textures = list(model["textures"].items())
    for i, (key, value) in enumerate(textures):
        lines.append(f"    {json.dumps(key)}: {json.dumps(value)}" + ("," if i < len(textures) - 1 else ""))
    lines += ["  },", '  "elements": [']
    elements = model["elements"]
    for i, element in enumerate(elements):
        lines += ["    {", f'      "from": {_inline(element["from"])},', f'      "to": {_inline(element["to"])},',
                  '      "faces": {']
        faces = list(element["faces"].items())
        for j, (name, spec) in enumerate(faces):
            lines.append(f"        {json.dumps(name)}: {_inline(spec)}" + ("," if j < len(faces) - 1 else ""))
        lines += ["      }", "    }" + ("," if i < len(elements) - 1 else "")]
    lines += ["  ]", "}"]
    return "\n".join(lines) + "\n"


def main() -> None:
    outputs = {
        "vs_cable": block_template(None, []),
        # The model's north is the front: the blockstate turns it to face the container.
        "vs_cable_faced": block_template(["north"], ["north"]),
        "vs_cable_faced_all": block_template(list(DIRECTIONS), list(DIRECTIONS)),
        "vs_cable_item_faced": item_template(faced=True),
        "cable_item": item_template(faced=False),
    }
    for name, model in outputs.items():
        (MODELS / f"{name}.json").write_text(render(model), encoding="utf-8", newline="\n")
    print(f"wrote {len(outputs)} cable models")


if __name__ == "__main__":
    main()
