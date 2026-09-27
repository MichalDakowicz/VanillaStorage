# Vanilla Storage UI previews

Generated pixel-art previews use the vanilla container palette, Minecraft's bitmap font and item textures,
and the layouts in the current screen/menu classes. Values and contents are sample data. Live screens still
draw through `VSPanel`; PNGs are review artifacts, not textures loaded by the mod.

Run `tools/generate_terminal_ui.py` for the [terminal preview](terminal-ui-preview.png), and
`tools/generate_ui_gallery.py` for the screens below. Both scripts work with Pillow. The local 26.2 merged
Minecraft jar supplies icons and font; without it, the scripts draw placeholder icons and fallback text.

## Contact sheets

- [Hub: seven tabs](vanilla-hub-gallery.png)
- [Other screens and overlays](vanilla-other-ui-gallery.png)

## Individual previews

| Screen | Preview |
| --- | --- |
| Network Hub: Map | [Map](ui-previews/hub-map.png) |
| Network Hub: Flow | [Flow](ui-previews/hub-flow.png) |
| Network Hub: Priority | [Priority](ui-previews/hub-priority.png) |
| Network Hub: Reserves | [Reserves](ui-previews/hub-reserves.png) |
| Network Hub: Cluster filter | [Cluster](ui-previews/hub-filter.png) |
| Network Hub: Groups | [Groups](ui-previews/hub-groups.png) |
| Network Hub: Health | [Health](ui-previews/hub-diagnostics.png) |
| Import Node | [Import](ui-previews/node-import.png) |
| Export Node | [Export](ui-previews/node-export.png) |
| Stock Node | [Stock](ui-previews/node-stock.png) |
| Artisan Bench | [Artisan Bench](ui-previews/artisan-bench.png) |
| Armory Rack | [Armory Rack](ui-previews/armory-rack.png) |
| Salvage Bench: Salvage | [Salvage](ui-previews/salvage.png) |
| Salvage Bench: Uncraft | [Uncraft](ui-previews/salvage-uncraft.png) |
| Salvage Bench: Automation | [Automation](ui-previews/salvage-automation.png) |
| Config Card | [Config Card](ui-previews/config-card.png) |
| Paint Brush face editor | [Faces](ui-previews/paint-faces.png) |
| Storage Manual | [Manual](ui-previews/storage-manual.png) |
| Workstations overlay | [Workstations](ui-previews/workstations.png) |
| Crafting planner overlay | [Planner](ui-previews/crafting-planner.png) |
| Network item picker | [Item picker](ui-previews/network-item-picker.png) |

The terminal preview shows the Crafting side tab and Tool Link station shortcuts. Runtime fetches linked
stations when the terminal opens. A station tab opens that block's real menu, as specified in `OVERVIEW.md`
§4.10; arbitrary workstation menus are not embedded inside the terminal's 3×3 well. Beside player inventory,
gold helmet, diamond pickaxe, and torch toggle whether armour, hotbar, and offhand stay during quick deposit.
