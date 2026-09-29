"""Regenerate every texture the mod ships, then the preview sheet.

    python tools/generate_textures.py

The order matters only for the preview, which reads the PNGs the other three have just written. See
docs/TEXTURES.md §6 for what each script owns.
"""

from __future__ import annotations

import sys

import generate_base_coat
import generate_items
import generate_overlays
import generate_texture_preview


def main() -> None:
    generate_base_coat.main()
    generate_overlays.main()
    generate_items.main()
    # The preview takes its output path from argv; called from here it should always write the default.
    sys.argv = sys.argv[:1]
    generate_texture_preview.main()


if __name__ == "__main__":
    main()
