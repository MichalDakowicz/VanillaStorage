# August 2026, second audit — what was fixed, and what was not

The first audit is `docs/CODE-AUDIT-2026-08.md` and `docs/AUDIT-2026-08-BUGS.md`. This is a second pass over the
same 211 files, and like the first one **no test round produced it**: it came from re-running that audit's
mechanical sweeps and adding two more.

`./gradlew build` and `./gradlew runGameTestServer` both pass. Nothing below has been seen in a running game;
every claim is about the source and cites the line it is about. What needs a real client is listed at the end.

---

## The sweeps, and what each one was worth

| Sweep | Result |
| --- | --- |
| Unused imports | Clean. The first audit's pass is holding. |
| Unreachable public methods | 27 flagged. Two were missing doors (§2, §3); the rest are redundant accessors or framework overrides. |
| Translation keys used vs defined | Clean — 198 keys and key-prefixes, expanded across every enum, against 405 defined. |
| Payload registration | Clean. All 26 payload records reach a handler. |
| **Config keys with no reader** *(new)* | One: `allowWorkstationSteps`. |
| **Stale gating comments** *(new)* | Two, and both were the biggest findings of the round. |

The last sweep is the one worth keeping. It greps for comments that defer work to a later phase — "not yet",
"this is 4.5", "lands when X lands" — and checks whether that phase has since shipped. It is cheap, and nothing
else finds what it finds: a comment saying *"blocked on X"* is invisible to every other check, reads as a
decision rather than as a debt, and stops being true **silently**, on the day X lands, in a file nobody has a
reason to reopen. Both of this round's stale gates had been false for a whole phase.

The unreachable-public-method sweep earns its place for the second time. It produced the first audit's headline
finding — four settings nothing could set — and two of this round's. Both times the tell was the same: **a
javadoc describing a caller that does not exist.** `cancelFor` said "which is what the screen's Cancel does" and
there was no Cancel. `anyOn` said "which is what puts the button on a terminal" and nothing called it. A method
whose comment names its caller is a method worth grepping for.

---

## 1. The Workstation Upgrade is craftable and does nothing — `[not fixed]`

It has a recipe (an iron block), an item model, an advancement and a tooltip, and it is the fifth of the five
upgrades §4.6 lists. `UpgradeSet#workstationSteps` — its entire effect — **has no callers**, and
`allowWorkstationSteps`, the config switch §4.6 names in print, is read by nothing. A player crafts it, slots it
into the Artisan Bench, and gets no change in behaviour and no message saying why.

**Why it was invisible.** `TASKLIST` 3.10 is `[x]` and says so honestly: *"Workstation is deliberately inert:
its effect is 'let the planner use Tool Link stations as steps', and Tool Links are 4.5."* That was true when
written. Tool Links shipped as 4.5 in Phase 4 and the note stayed. The same sentence sits in the code, in
`UpgradeSet:114`: *"the feature itself is Phase 4, so this answers a question nothing asks yet."*

**Why it is not fixed here.** It is not a call site. `VanillaRecipeIndex` imports `CraftingRecipe` and nothing
else, so smelting, blasting, smithing and stonecutting are not in the planner's recipe tree at all; and
`CraftingJobs.Job` has no notion of a step that runs somewhere other than the bench it is anchored to. That is a
feature, not a repair, and doing it inside an audit round would have meant shipping the largest untested change
in the round. It is `TASKLIST` B10 and §14's carried-forward item 6, and both now describe the real shape of the
work rather than pointing at a blocker that has gone.

## 2. A crafting job could not be cancelled — `[fixed]`

`CraftingJobs#cancelFor(data, network, owner)` is written, correct, and documented as *"Drops a player's jobs on
one network, which is what the screen's Cancel does."* There was no Cancel: no button, no payload, no handler.
The only thing that stopped a job was `cancelAt`, which fires when the Artisan Bench is **broken**.

So breaking your bench was the cancel gesture, on the one feature where it matters most — the Bulk Upgrade
exists precisely to let jobs queue and keep running while you walk away (§4.6), and a mistyped 384 ran to
completion pulling ingredients out of the network the whole time.

**The fix.** Cancel is a button on the planner's footer, drawn only when this player has jobs on this network,
and it rides on `CraftQueryPayload` rather than arriving as a payload of its own — because the answer a player
wants after cancelling is the planner with the count back at zero, which is the answer that query already
sends. The chip click travels the same way for the same reason, and that precedent is written in the payload's
own javadoc. `CraftPlanPayload` carries the count back; it is on the plan rather than pushed, because the
planner re-asks after every change of amount and every chip click, so the number is as fresh as the diagram
beside it and a screen nobody has open costs nothing.

**One press, no arming**, where the reserve confirmation of §5.3 takes two. This is decision 25 in §13 and the
reasoning is decision 20 read backwards: a confirmation stands in the way of *losing* something, a job holds no
items, and the press that reaches for Cancel is nearly always undoing a mistake. Making that hard is the
confirmation working backwards — the same argument the first audit made for turning Void Overflow *off* in one
click.

The owner is the sender and the network is the terminal's, so neither is named in the packet and neither can be
forged.

## 3. The Workstations button opened an empty panel — `[fixed]`

The button's own comment states the rule — *"a button that opens an empty panel is a worse promise than no
button"* — and it was tested against the wrong thing. Visibility came from whether the network carries a Tool
Link, not from whether any Tool Link had **adopted** a workstation. A Tool Link placed one block too far from
the furnace — the exact mistake `ToolLinkBlock`'s own javadoc says the block invites — put a button on the
terminal that opened an empty list. `StationLinks#anyOn` is the check that answers this properly and had no
callers.

**The cheap test was chosen for a real reason, and the reason was right.** Adoption costs six block reads per
Tool Link, and a terminal delta goes out whenever the index version moves — which on a base anybody is using is
constantly. Asking per sync would have put a look at the world behind every hopper on the base.

The conclusion drawn from it was one step short. The client reads this value only when it *builds* the button,
in `init`. So the real question is asked on the full snapshot — one per screen opened — and every delta after
that carries the answer forward. The payload's javadoc now records both halves, because the half that was right
is the half a future round would otherwise undo.

## 4. Diagnostics was missing two of the six rows §6 lists — `[fixed]`

§6 tab 6 ends *"uplink/beacon status, Tool Link status, crafting job queue"*. Tool Link status was there; the
other two were not, despite crafting jobs shipping in Phase 3 and the Beacon Uplink, Resonator and Echo Anchor
shipping in Phase 4. `NetworkDiagnostics` carried no field for either.

**What kept them out was a comment, not a decision.** The javadoc above `drawDiagnostics` said rows for
*"crafting jobs, uplink status, Tool Links"* were absent because they *"do not exist yet"* — correct when
written, and still sitting there three phases later with the Tool Links row rendering forty lines below it. The
rule it states is a good one and it is now stated as what it actually is: **per network, not per phase.** A
network with no jobs and no wireless still sees no rows for them.

**The two new rows.** Jobs are counted for the whole network rather than for the reader: a job somebody else
queued is every bit as much a reason the iron is disappearing. The stalled count is said out loud beside the
total, because "8 jobs" and "8 jobs, 6 stuck" are opposite states and only one needs acting on. Wireless
reports the *granted* tier rather than the *reaching* one — the tab answers "what does this network have", and
a player reading it is stood at the hub, where "does it reach me" is always yes and therefore says nothing. An
obstructed uplink is its own field rather than a tier value: it is the one wireless failure fixed by repairing
something instead of by building something, so it shows even when the tier it would grant is not the network's
best.

Neither costs a look at the world. `WirelessReach#grantedOn` reads the graph and the uplink cache, and keeping
the `switches()` reading private there means the tier the tab shows and the tier a terminal is granted cannot
drift apart.

## 5. The pin mark answered half of "will Space eat this" — `[fixed]`

`drawPins`'s javadoc: *"the mark is the answer to 'will Space eat this'."* It drew the amber corner for
`keep.keeps(stack)` — pins and the `never_deposit` tag — and never asked `keep.keepsSlot`, which is the other
half the server checks. With "keep hotbar" on, every hotbar slot was protected and not one of them was marked.

Same shape as the bug the first test round found in this exact method: the behaviour was right and the pixel
that says so was missing. Both reasons now draw the same mark deliberately — a player is asking whether the key
will take the item, not which rule spared it.

Crafting-grid slots are skipped by asking whether the slot's container is the player's inventory, rather than by
a slot-number range, so the check cannot drift when the grid moves.

## 6. `RateWindow` froze instead of expiring after a backwards clock — `[fixed]`

`advanceTo` refused to rewind — right — but returned without clearing, so the window kept a high-water mark it
could not reach. Nothing expired and nothing advanced until game time climbed back past it, and "structural
rebuilds per minute" accumulated with **no expiry at all** for as long as the jump was wide. A tab whose whole
job is being trustworthy about cost could report a number that only ever went up.

A backwards jump is a discontinuity: the window is measured against a clock that has stopped existing, so it is
thrown away rather than kept.

**The old comment blamed `/time set`, and that is not what does it.** In 26.2 that command moves a `WorldClock`
through `ServerClockManager` and never touches `getGameTime()`, which is monotonic for a running level; nor does
a reload, since this window is not persisted. **So this is a hypothesis-shaped finding and is labelled as one:**
the branch is defensive and no one has demonstrably hit it. It is fixed anyway, because a rate counter that goes
wrong quietly is exactly the sort of diagnostic that starts lying, and because the comment asserting a cause
that cannot happen would have survived another three audits.

`RateWindow` is Minecraft-free and had no tests, which is how this survived at all. It has eleven now. The two
that name the rewind were **run against the old `advanceTo` and fail there**, and the other nine pin the expiry
behaviour that was already correct.

## 7. The reserve gametest asserted a simulation — `[fixed]`

`extractLeavesReserve` passed `simulate = true`, so it asserted that the planner returns 24 — which
`ExtractPlanner`'s unit tests already say, without needing a world. What only a world can check is that
committing the plan takes 24 ingots out of a real chest and leaves exactly the reserve behind, and that was
untested. Reporting 24 and moving 40 would have passed.

It now commits and reads the chest back through the chest's own container, the same way `fill` writes it: an
index that agreed with a router that had not moved anything would be two halves of the code under test agreeing
with each other. One of two gametests in the mod, and `CLAUDE.md` already warns that a green run here is a floor
rather than coverage — this raises the floor.

## 8. Rebindable keys did not exist — `[fixed]`

§7 closes with *"full keyboard navigation, narration strings, rebindable keys"*. There was no `KeyMapping`
anywhere in the mod and quick deposit was a literal `GLFW_KEY_SPACE` comparison inside the terminal screen.

Not a small omission for this key in particular: Space is Jump, so a player who has moved Jump moved it for a
reason, and anyone on a layout or an accessibility setup where Space is awkward had no recourse at all. Space
stays the default — it is what §7 documents and what fingers already know — but it is a default now rather than
the only option.

Bound in the **GUI** conflict context rather than the universal one, which is what stops the Controls screen
painting it red against Jump; without that, shipping a default of Space would have meant shipping a conflict
warning to every player. Read through `KeyMapping#matches(KeyEvent)` rather than `isDown` or `consumeClick`,
which are for the game's own input loop and do not run while a screen holds the keyboard.

**Narration and full keyboard navigation, the other two thirds of that sentence, are not fixed.** They cannot be
inherited: the item grid is deliberately not made of vanilla slots (§10), so vanilla's own slot narration does
not cover it and this has to be written. It is `TASKLIST` B11.

## 9. §7's deposit trail — `[fixed]`

*"Subtle item-fly particles from terminal toward the receiving cluster (config, on) so routing reads at a
glance."* Never built, and it had no `TASKLIST` line in any phase — it was in the spec and in no plan. It is the
only thing in §7 that makes a routing decision visible without opening a screen; the Hub's Flow tab answers the
same question properly, but you have to go and ask it, and the answer a player wants after pressing deposit is
"where did that go" while they are still stood there.

Server-side with no payload: `sendParticles` already distributes to whoever is near enough to see, which is
exactly the audience, and a payload of our own would have to work that audience out a second time.

**Bounded per gesture, not per insert, and that is the load-bearing decision** (§13, decision 26). Quick deposit
inserts once per inventory slot, so a per-insert cap of three destinations would have been over a hundred trails
for one keypress. A shared budget also dedupes across stacks, so thirty-six stacks that all went to the same
chest wall draw one line. A cluster too far away to see is skipped and **does not spend a slot**, or three
distant clusters early in a plan would use up the budget and the wall the player is actually looking at would
get nothing.

`routingParticles` is the "(config, on)" §7 asks for by name.

## 10. A bare search prefix meant four different things — `[fixed]`

`@` matched everything, because `"".contains("")` is true. `#` matched anything carrying any tag at all. `$` and
`*` matched nothing and emptied the grid. A lone `>` fell through to a plain text match on the arrow and emptied
it too — despite the comment on `compare` promising the opposite, which makes this the fix for that promise
rather than a new rule.

All six now contribute nothing, which is what the surrounding loop already does with an empty term, and the
answer that keeps the grid still while somebody types `@minecraft` one character at a time. Only the prefix
alone: `>abc` is still a text match, as `compare` documents.

## 11. §7 and §5.6 contradicted themselves about the tooltip — `[fixed, in the spec]`

Two bullets promised a **per-cluster breakdown** on hover in the terminal. A third bullet in the same section —
the one explaining why Cluster order is not a sort — says the terminal *"deliberately syncs a network-wide
aggregate with no per-cluster breakdown"* and cites §10's budget at 50k items and eight open terminals.

Both cannot be true, and the second is the reasoned one: the numbers a breakdown would need are not on the
client at all, so a tooltip cannot show them. **This is a decision, not a defect** — the spec was wrong and the
code was right. Both lines now say what the terminal really shows (total held, and how much of it is offline)
and point at the Flow tab, which is where §7 already sends the same question one bullet earlier. §13, decision
24, with the same root cause as decision 21.

---

## Not fixed, and why

- **The Workstation Upgrade (§1 above).** A feature, not a repair. `TASKLIST` B10.
- **Narration and keyboard navigation (§8 above).** Has to be written, not inherited. `TASKLIST` B11.
- **Twenty-five further unreachable public methods.** `toggleTag`, `toggleMod`, `forItem`, `isPinned`,
  `reserveView`, `successorOf`, `baseTier`, `hasChains` and the rest. Every one was checked and every one is a
  redundant convenience wrapper whose job is genuinely done another way — `ItemFilter#toggleTag` is dead because
  the Hub screen edits tag lists through `withTags`, not because tag filters are unreachable. So nothing is
  missing and no behaviour is affected; it is 25 methods a future round has to read past. Left alone in an audit
  round on purpose: deleting them is a diff that touches eleven files and proves nothing, and the sweep that
  finds them should be in CI instead (`TASKLIST` B12).
- **`VSPayloads`' last three registrations use fully-qualified names inline** while the first twenty use
  imports. It is the one file in the mod that reads as two files. Cosmetic; not worth a commit of its own in a
  round whose other commits touch behaviour.
- **§7 says pinned items show "a small lock icon"** and they show a 4×4 amber square. Either draw a lock or
  reword the line; both are fine and neither is a bug. Not decided.

## Needs a real game

Everything here compiles and the unit tests and gametests pass, but eight of the eleven touch a screen, and this
round has not been played:

1. **The Cancel button** — that it draws only when you have jobs, that its 48 pixels are clickable where they
   look clickable at every GUI scale, and that the summary text beside it clips rather than running underneath.
2. **The two Diagnostics rows** — that they appear on a network with jobs and wireless and stay absent on one
   without, and that the stalled colour is legible.
3. **The Workstations button** — that a Tool Link adopting nothing now leaves it hidden, and that placing a
   workstation beside that Tool Link makes it appear on the **next** terminal open (it will not appear while the
   screen is already open; that was true before this change too).
4. **The pin marks on the hotbar** with "keep hotbar" on.
5. **The keybinding** — that it appears in Controls under "Vanilla Storage", that rebinding it works, and that
   it does not read as conflicting with Jump.
6. **The deposit trail** — the one most likely to need tuning by eye. Whether five marks is too few or too many,
   whether the arc reads, and whether a quick deposit is informative or a mess.
7. **The search prefixes** — that typing `@minecraft` a character at a time no longer flashes the whole network.
