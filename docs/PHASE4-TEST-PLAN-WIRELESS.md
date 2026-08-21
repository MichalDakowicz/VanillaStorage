# Phase 4 — Manual Test Plan (part 1: wireless — Resonator, Wireless Terminal, Beacon Uplink, Echo Anchor)

Same shape as every round before it: do the thing, expect exactly that, write what actually happened in
**Result**. `WirelessTierTest` passes and the build is green, but **none of this has been in a running game
yet** — and two of the four blocks in it (the Beacon Uplink and the Echo Anchor) did not exist at all before
this round, while the Resonator and the Wireless Terminal existed in code with no model, no recipe and no loot
table, which means nobody has ever placed one.

This covers roadmap items **4.1–4.4**. Items 4.5–4.11 (Tool Links, Backpack Dock, Sophisticated) are not built.

**Setup**

1. Creative, and a working network: hub, a link on a chest cluster, a terminal, a trim run. Any Phase 3 network
   will do.
2. New in the creative tab: **Resonator**, **Beacon Uplink**, **Echo Anchor**, **Wireless Terminal**.
3. A **restart of the client is required** — four of these registry entries, their models, their recipes and
   their loot tables are all new since the jar you tested Phase 3 with.
4. Have on hand: materials for a **full four-layer beacon** (164 mineral blocks and a Nether star, or creative),
   an ender pearl, echo shards, amethyst and diamond blocks.
5. `/vstorage graph` counts wiring by kind and is the fastest way to see that a new block joined the network.

⚠ **The beacon has to be a real beacon**: four complete layers *and* a clear view of the sky. A beacon with a
block over it is exactly the case row WD5 is about, so do not build the test roof by accident.

---

## WA. The blocks place and behave like ours (4.1, 4.3, 4.4)

| #   | Test                                                                        | Expected result                                                                       | Result |
| --- | --------------------------------------------------------------------------- | ------------------------------------------------------------------------------------- | ------ |
| WA1 | Craft a Resonator: amethyst block + 4 copper ingots + Storage Chip          | One Resonator                                                                          |        |
| WA2 | Craft a Beacon Uplink: Resonator + diamond block + 2 amethyst blocks        | One Beacon Uplink                                                                      |        |
| WA3 | Craft an Echo Anchor: 4 echo shards + amethyst block + Storage Chip         | One Echo Anchor                                                                        |        |
| WA4 | Craft a Wireless Terminal: Storage Terminal + ender pearl + amethyst block  | One Wireless Terminal. Any frame material of terminal works, and the result is plain   |        |
| WA5 | Place each of the three blocks against a trim run                           | Each joins the network; `/vstorage graph` counts them                                  |        |
| WA6 | Break each of the three **with a pickaxe**                                  | Breaks in about a second and drops itself. Keeps its frame material                     |        |
| WA7 | Break one **by hand**                                                       | Slow, and drops nothing — they are pickaxe blocks, like the hub                          |        |
| WA8 | Sneak-scroll each of the three                                              | Frame material cycles, same as every other block of ours                                 |        |
| WA9 | Right-click a Resonator with a dye, then with a plain block                 | Dyes; then wears the block as a facade. Sneak-right-click empty-handed strips it        |        |
| WA10| Do the same to a **Beacon Uplink** with the dye in hand and no Tuner        | It reports its beacon status instead of painting — the uplink has a click action, so painting needs the Tuner in the other hand |  |
| WA11| Hold the Tuner and right-click the uplink with a dye                        | Now it dyes                                                                             |        |
| WA12| Place a Resonator touching no network at all                                | It places, and the actionbar hint says it is connected to nothing                        |        |
| WA13| Reload the world with all three placed                                      | All three are still on the network — `/vstorage graph` unchanged                          |        |

## WB. Linking (4.2)

| #   | Test                                                        | Expected result                                                            | Result |
| --- | ----------------------------------------------------------- | -------------------------------------------------------------------------- | ------ |
| WB1 | Right-click the ground with an unlinked Wireless Terminal    | Actionbar: "Not linked — right-click a Network Hub with this first."         |        |
| WB2 | Right-click your **hub**                                     | Actionbar: "Linked to the hub at x, y, z."                                   |        |
| WB3 | Right-click the hub again with the same terminal              | Links again, to the same place. Relinking is never refused                   |        |
| WB4 | Link it to a **second** network's hub                        | It now points at that one; one terminal, one network                        |        |
| WB5 | Break the hub it is linked to, then use the terminal          | It refuses. It does **not** open some other network that happens to be there |        |
| WB6 | Put the hub back in the same place and use the terminal       | Works again, with no relinking                                              |        |

## WC. Local range (4.1)

| #   | Test                                                                  | Expected result                                                                | Result |
| --- | --------------------------------------------------------------------- | ------------------------------------------------------------------------------ | ------ |
| WC1 | With **no** Resonator on the network, right-click with the terminal    | "This network has no wireless range — place a Resonator on it."                  |        |
| WC2 | Place a Resonator on the network, stand beside it, right-click         | The terminal opens. Actionbar: "Connected through a Resonator."                  |        |
| WC3 | Withdraw and deposit through it                                        | Behaves exactly like a wall terminal, same grid size                            |        |
| WC4 | Look for a crafting grid in it                                         | There is none — a Wireless Terminal is the item list, search and actions        |        |
| WC5 | Walk to ~30 blocks from the Resonator and use it                        | Still opens                                                                     |        |
| WC6 | Walk to ~40 blocks and use it                                           | "Out of range — walk closer to a Resonator, or build a Beacon Uplink."           |        |
| WC7 | Stand 30 blocks **below** it (dig down) and use it                      | Still opens — the radius is a sphere, not a column                               |        |
| WC8 | Open it in range, then walk out of range with the screen open            | The screen closes on its own rather than continuing to work                      |        |
| WC9 | Open it, then swap it out of both hands                                 | The screen closes                                                                |        |
| WC10| Two Resonators 50 blocks apart; stand near each in turn                  | Both work. Standing between them, out of both radii, neither does — they do not add up |  |
| WC11| Resize the grid by dragging the grip, then reopen                        | The new size is kept, same as a wall terminal (per player)                        |        |
| WC12| Set `wireless.local = false`, restart, stand next to the Resonator       | "This network has no wireless range…" — the switch wins                          |        |

## WD. The Beacon Uplink (4.3)

| #   | Test                                                                        | Expected result                                                                 | Result |
| --- | --------------------------------------------------------------------------- | ------------------------------------------------------------------------------- | ------ |
| WD1 | Place an uplink on the network with **no beacon** anywhere, right-click it   | "No lit four-layer beacon within 16 blocks."                                      |        |
| WD2 | Build a full four-layer beacon within 16 blocks and right-click the uplink   | "Beacon found at x, y, z. This network is reachable dimension-wide." Within ~5s   |        |
| WD3 | Take the Resonator off the network entirely, then use the terminal 500 blocks away, same dimension | It opens. Actionbar: "Connected through the Beacon Uplink."   |        |
| WD4 | Take **one block** out of the beacon's bottom layer                          | Within ~5 seconds the uplink reports offline, and the terminal says "Uplink offline — beacon obstructed." |  |
| WD5 | Put it back, then place any solid block directly above the beacon             | Same: offline, "beacon obstructed" — the beam is what is being read                |        |
| WD6 | Build the beacon **20 blocks** from the uplink                                | Not accepted: too far. 16 is the radius, and it is a sphere                        |        |
| WD7 | Build a **three-layer** beacon within 16 blocks                               | Not accepted — four layers, exactly as §4.11 says                                 |        |
| WD8 | Two beacons in range, break the nearer one                                    | Still active, on the other one                                                     |        |
| WD9 | With the uplink working, go to the **Nether** and use the terminal            | It refuses: whole-dimension range stops at the dimension                            |        |
| WD10| Walk 200 blocks away so the beacon's chunk unloads, then use the terminal     | It refuses rather than working off a stale answer, and says the uplink is offline    |        |
| WD11| Come back, wait ~5 seconds                                                     | Works again with no interaction                                                     |        |
| WD12| Set `wireless.unlimited = false`, restart, right-click the uplink              | "Dimension-wide wireless is disabled on this server."                               |        |
| WD13| With it still false, stand next to a Resonator and use the terminal            | Still works — turning off a tier does not take the ones below it                     |        |
| WD14| Reload the world with the uplink and beacon standing                           | Uplink is active again within ~5 seconds of the chunk loading                        |        |
| WD15| Break the uplink while a wireless terminal is open 300 blocks away              | The screen closes                                                                    |        |

## WE. The Echo Anchor (4.4)

| #   | Test                                                                       | Expected result                                                            | Result |
| --- | -------------------------------------------------------------------------- | -------------------------------------------------------------------------- | ------ |
| WE1 | Anchor on the network, **no** uplink; go to the Nether and use the terminal | It refuses. An anchor grants nothing on its own                              |        |
| WE2 | Add a working uplink, stay in the Overworld, use the terminal                | Opens: "Connected across dimensions through the Echo Anchor."                |        |
| WE3 | Go to the **Nether** and use it                                              | Opens, and shows the Overworld network's items                              |        |
| WE4 | Withdraw a stack in the Nether                                                | The items leave the Overworld chests; `/vstorage index` agrees              |        |
| WE5 | Deposit in the Nether                                                         | Routed by the normal rules into the Overworld network                        |        |
| WE6 | Go to the **End** and use it                                                  | Works too — "all dimensions" means all of them                               |        |
| WE7 | Break the beacon while you are in the Nether, wait ~5s, use it again          | Refuses: the anchor raises the uplink's reach, it does not replace it        |        |
| WE8 | Set `wireless.crossDimension = false`, restart, use it in the Nether          | Refuses. In the Overworld it still works at whole-dimension range            |        |
| WE9 | Set `wireless.unlimited = false` and `crossDimension = true`, restart          | Cross-dimension is **also** off — the uplink is what it is built on           |        |
| WE10| Break the anchor while a terminal is open in another dimension                 | The screen closes                                                            |        |

## WF. The promise in §10 (4.1–4.4)

| #   | Test                                                                                   | Expected result                                                          | Result |
| --- | -------------------------------------------------------------------------------------- | ------------------------------------------------------------------------ | ------ |
| WF1 | With no wireless blocks placed at all, watch `/vstorage index` cost per tick             | Unchanged from Phase 3 — nothing wireless costs anything when unbuilt      |        |
| WF2 | Place an uplink and a beacon, leave a wireless terminal **open**, watch the cost         | Still flat. The beacon is re-read every 100 ticks, not every tick          |        |
| WF3 | Place six uplinks and six beacons, leave a terminal open, watch the cost                 | Still flat, and no tick spike — the checks are staggered by position       |        |
| WF4 | Set `wireless.uplinkCheckInterval = 20`, restart, repeat WF3                              | Measurably more work but still small; this is the knob if it ever matters  |        |

## WG. Chunk loading (§3.3, added after round 3)

**This reverses the old "never force-loads" promise**, so the point of this section is as much "is it bounded"
as "does it work". `network.forceLoadChunks` is on by default; `/vstorage graph` prints how many chunks are held
against `network.maxForcedChunks`.

| #   | Test                                                                                   | Expected result                                                                     | Result |
| --- | -------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------- | ------ |
| WG1 | Build a network, run `/vstorage graph`                                                  | A "Chunks held loaded: N of a maximum 512 (force-loading on)" line, N ≥ 1            |        |
| WG2 | Walk 300 blocks away, open a wireless terminal (or come back and open a wall terminal)  | Nothing is greyed out; counts are real, not last-known                               |        |
| WG3 | Walk that far away with an Import Node running into the network                          | It keeps importing — check the count went up while you were away                     |        |
| WG4 | Same, with a crafting job queued                                                        | The job finishes while you are away                                                  |        |
| WG5 | Walk away from a Beacon Uplink's beacon, then use the wireless terminal                  | Still "Connected through the Beacon Uplink" — the beacon's chunk is held too         |        |
| WG6 | `/vstorage graph` after adding a chest to a cluster in a new chunk                       | The held count goes up within a second or two                                        |        |
| WG7 | Break the chest again                                                                   | The held count goes back down                                                        |        |
| WG8 | Mine the **hub**                                                                        | Held count drops to whatever the uplinks own — an inert network holds nothing        |        |
| WG9 | Place a second hub on the same network (a conflict)                                     | Held count drops to zero: a conflicted network is not a network                      |        |
| WG10| Quit to title, reload the world, `/vstorage graph` without going near the base           | The chunks are held again                                                            |        |
| WG11| `/forceload query` in the base's chunks                                                 | **Nothing of ours listed** — vstorage uses its own tickets, not vanilla forceload    |        |
| WG12| Stand in the base at night with the doors open                                          | Normal spawning. Then walk away and come back: no accumulated mob crowd in the storage room — held chunks do not spawn mobs |  |
| WG13| Set `maxForcedChunks = 1`, restart, `/vstorage graph`                                    | One chunk held, a warning in the server log once, and the rest of the base offline as before |  |
| WG14| Set `forceLoadChunks = false`, restart, walk away and open a terminal                     | Offline rows are back, exactly as they used to be                                    |        |
| WG15| With it off, `/vstorage graph`                                                            | "Chunks held loaded: 0 of a maximum 512 (force-loading off)"                          |        |

---

## Notes for whoever runs this

- **The uplink is deliberately up to five seconds stale.** Every row that breaks or repairs a beacon says
  "within ~5 seconds" for that reason: the check is a timer (`wireless.uplinkCheckInterval`, 100 ticks), because
  a beacon sixteen blocks away has no way to notify us and reading it per tick is the one thing §10 forbids. If
  a row reports "it took a moment", that is the design; if it reports "it never came back", that is a bug.
- **`/vstorage graph` is the check for "did it join the network".** All three blocks are wiring, so a Resonator
  that is not counted there is not going to grant anything however close you stand to it.
- **Chunk loading is a reversal, not a bug fix.** §3.3 used to promise the mod never force-loaded anything. If
  you would rather have that back, `network.forceLoadChunks = false` is it, and WG14/WG15 are the rows that check
  the switch really does restore the old behaviour rather than half of it.
- **Config changes need a restart**, not a `/reload`: `wireless.*` and `network.*` are server config.
- Anything not run, write "not tested" rather than leaving it blank — a blank row and a failed row read the same
  in a week's time.
