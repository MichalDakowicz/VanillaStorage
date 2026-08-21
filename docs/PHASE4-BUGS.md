# Round 4 — what the fourth test round found

Round 4's earlier entries are the decisions and crashes recorded in `docs/TASKLIST.md` under **Round 4**. This file
is the long form for the ones that needed one.

---

## 1. The Crafting Terminal never got its item list — `[fixed]`

> *"the crafting grid still doesnt work, it shows loading system and doesnt change i can input items and only they
> show until i close and reopen the menu, the normal terminal and the wireless work fine"*

Two halves of that report are the diagnosis, and neither is the crafting grid. **"It shows loading"** means the
client has had no snapshot: that text is drawn only while `TerminalMenu#hasSynced` is false. **"I can input items
and only they show"** means the client *is* receiving traffic — those rows are the deltas for what was just
deposited. A client holding deltas and no snapshot is precisely the state the delta protocol cannot be in, and the
log said so outright:

```
[12:38:40] [Server thread/INFO]: Terminal at BlockPos{x=-5, y=-59, z=-9} synced: menu 2, network 0, status ACTIVE, 49 rows, crafting grid
[12:38:40] [Render thread/WARN]: Dropped a terminal snapshot for menu 2: open menu is net.minecraft.world.inventory.InventoryMenu id 0
[12:38:40] [Render thread/INFO]: Terminal screen has no sync yet: menu 2, revision 0, crafting true, open menu TerminalMenu id 2, same instance true
```

The server built the 49 rows and sent them; the client discarded them because at the moment the payload was handled
its open menu was still the inventory, and a snapshot naming a container the client does not have is dropped
(`VSPayloads#terminalSync`). Eight seconds later a plain terminal on the *same network* opened and applied its 49
rows first time — so the drop is a race on open, not a fault, and it is not specific to the Crafting Terminal. The
plain terminal was winning it; the crafting one lost it twice in one session.

The recovery path for exactly this was written last round: the screen notices it has nothing and asks again
(`TerminalActionPayload.Action.RESYNC`). **It had never once worked.** The server's throttle was

```java
private long lastResyncTick = Long.MIN_VALUE;
...
if (now - this.lastResyncTick < RESYNC_COOLDOWN_TICKS) return;
```

and `now - Long.MIN_VALUE` overflows to a negative number, which is smaller than any cooldown. So the **first**
request was refused — and because a refusal records no time, so was every request after it, for the life of the
menu. The screen asked three times, on schedule, and was told nothing three times.

Three changes, because the failure had three independent enablers:

* **The throttle is now `network/sync/ResyncThrottle`,** game-free, with "has anything been allowed yet" tracked as
  a boolean instead of inferred from a sentinel timestamp. Time going backwards — which a world reload can do —
  counts as an ask rather than as a very long cooldown. `ResyncThrottleTest` pins all of it, including the first-ask
  case the old arithmetic got wrong.
* **`hasSynced` means "a full snapshot arrived", not "a packet arrived".** It used to be `clientRevision > 0`, so
  the first delta after a dropped snapshot marked the screen as synced and stopped it asking — which is exactly the
  "only the items I put in show" state, made permanent by the code meant to escape it.
* **The screen's first ask is at 2 ticks rather than 20.** The drop this exists for happens on open, so a full
  second of "Reading the network" was a second spent in the one case the retry was written for. The later asks stay
  20 ticks apart, counted from the first, so none of the three lands inside the server's own cooldown.

Not changed: the server still pushes the first snapshot the tick the menu opens. It is the fast path and it usually
wins; when it does not, the ask now costs one round trip and the list appears in about a tenth of a second.

**Worth remembering as a shape of bug:** a recovery path that is never exercised in normal play is code that has
never run. The two log lines added last round are what made this fifteen minutes' work instead of a round of
guessing — the server said "I sent 49 rows", the client said "I dropped 49 rows", and the only question left was
why the retry did not fire.
