# Minecraft 26.2 / NeoForge 26.2.0.63 — API notes

## Refill-safe slot locks and quick-deposit keys (Portion 16)

Verified patched `InputConstants.isKeyDown(Window, int)` and `KeyMapping.getKey()`: sample raw KEYSYM state on
screen/tab creation instead of GUI-context `KeyMapping.isDown`. `KeyEvent` does not carry PRESS/REPEAT action,
so a game-free release/press latch blocks held-on-open and repeated presses. `ScreenEvent.KeyPressed.Pre` and
`KeyReleased.Pre` expose `getKeyEvent()` and reach the native backpack even when its own widgets own focus.

Verified upstream Sophisticated Backpacks `26.2` RefillUpgradeWrapper and installed 26.2-3.25.92.2105 signatures:
the constructor takes `(IStorageWrapper, ItemStack, Consumer<ItemStack>)`; `getFilterLogic()` supports exact
component matching, and `tick(Entity, Level, BlockPos)` refills through the player's item capability. Its ANY
target counts exact ItemResource matches. A keep component changes that resource; a player-owned slot lock does
not. The installed integration test uses that real wrapper/filter/tick path.

Backpack dump inserts into the actual InventoryHandler and extracts from PlayerInventoryWrapper in the same
NeoForge transaction. Native capacity/slot rules apply and no network link is needed. Source slots come only
from the open menu's real player inventory and must allow pickup, preserving the owner backpack and binding
constraints. The client chooses the existing B/S inventory destination; server validates and applies keep rules.

The optional `locked_slots` KeepList field is persisted on the existing copy-on-death attachment. Legacy `kept`
components remain registered only for loading/migration, then are stripped. Keep-list packet version is 10.

## Shift-crafting output limits (Portion 15)

Verified upstream Core `CraftingUpgradeContainer` and `StorageContainerMenuBase` on branch `26.2`, and
`javap` on installed Core `26.2-1.4.102.2285`: `getRepeatedQuickMoveLimit(Slot, ItemStack)` returns a number
of recipe runs, including the first quick move. A positive value bounds the native loop even when refill is
disabled; zero selects its fallback repeat loop. The transferred stack carries the count of one recipe's
output. Our subclass divides the output's stack size by that count for one-stack shift-clicks. Its transient
maximum flag is set only around a validated server-side native click; Core retains all consumption and routing.

## Anvil wear during inline result take (Portion 15)

Verified patched `AnvilMenu#onTake` and Easy Anvils `26.2.x` `AnvilMenuMixin` /
`ItemInteractionHandler#onTakeAnvilOutputItemStack`: both damage the world block synchronously during result
take, using `AnvilBlock.damage(BlockState)`; final damage removes the block. Easy Anvils replaces that callback
and can exempt rename-only operations from wear, so the regression repairs damaged gear in Survival instead.
`Player#getRandom().setSeed(long)` controls the damage roll; spending levels does not consume this RNG.
The host accepts only the exact `AnvilBlock.damage` successor observed during the click, not arbitrary anvil
replacement between ticks. Vanilla and profile Easy Anvils are exercised with the same deterministic test.

## Explicit inventory insertion for displaced inputs (Portion 15)

Verified NeoForge 26.2.0.63 `PlayerInventoryWrapper` source: `of(Player)` wraps the player's inventory, and
`insert(ItemResource, int, TransactionContext)` returns an accepted count. Unlike `Inventory.add`, this lets
the return path retain a partial refusal and preserves overflow even in Creative. Routing uses the existing
`NetworkRouter.insert(..., false, false)` overload to disable configured void overflow for automatic returns.
The manual-workspace whitelist excludes chest/furnace/brewing inventories; input slots must accept their
current stack, which excludes generated result slots before any native cleanup runs.

`runGameTestServer` takes one test pattern: a comma-separated value is treated as one unmatched pattern and
can leave only Minecraft's built-in test running. Validate the reported test count; full Portion 15 suites
contain 34 required tests (33 mod tests plus the built-in).

Everything here was read out of the decompiled sources produced by ModDevGradle
(`build/moddev/artifacts/minecraft-patched-26.2.0.63-sources.jar` and the NeoForge sources jar in
the Gradle cache), not from memory. 26.x renamed and restructured a lot relative to 1.21.x, so
anything not listed here should be checked in those jars before it is used.

To re-extract the sources for grepping:

```bash
jar xf build/moddev/artifacts/minecraft-patched-26.2.0.63-sources.jar          # net.minecraft only
jar xf ~/.gradle/caches/modules-2/files-2.1/net.neoforged/neoforge/26.2.0.63/*/neoforge-26.2.0.63-sources.jar
```

On Windows without `jar` on the path, use .NET rather than `Expand-Archive` — the Minecraft sources jar
holds ~26,500 entries and `Expand-Archive` takes tens of minutes on it, where this takes seconds:

```powershell
Copy-Item <the>.jar sources.zip            # Expand-Archive/ZipFile only accept .zip
Add-Type -AssemblyName System.IO.Compression.FileSystem
[System.IO.Compression.ZipFile]::ExtractToDirectory("sources.zip", "out")
```

---

## 1. Renames that break 1.21-era code

| 1.21.x                                              | 26.2                                                                                                        |
| --------------------------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| `net.minecraft.resources.ResourceLocation`          | **`net.minecraft.resources.Identifier`**                                                                    |
| `ResourceLocation.fromNamespaceAndPath`             | `Identifier.fromNamespaceAndPath`                                                                           |
| `ResourceLocation.withDefaultNamespace`             | `Identifier.withDefaultNamespace`                                                                           |
| `GuiGraphics`                                       | **`net.minecraft.client.gui.GuiGraphicsExtractor`**                                                         |
| `Screen#render(GuiGraphics, …)`                     | `Screen#extractRenderState(GuiGraphicsExtractor, int, int, float)`                                          |
| `AbstractContainerScreen#renderBg`                  | `#extractBackground(GuiGraphicsExtractor, int, int, float)`                                                 |
| `AbstractContainerScreen#renderLabels`              | `#extractLabels(GuiGraphicsExtractor, int, int)`                                                            |
| `GuiGraphics#drawString`                            | `GuiGraphicsExtractor#text(Font, …)`                                                                        |
| `GuiGraphics#renderItem`                            | `GuiGraphicsExtractor#item(ItemStack, int, int)`                                                            |
| `GuiGraphics#renderTooltip`                         | `GuiGraphicsExtractor#setTooltipForNextFrame(…)`                                                            |
| `mouseClicked(double, double, int)`                 | `mouseClicked(MouseButtonEvent, boolean doubleClick)`                                                       |
| `keyPressed(int, int, int)`                         | `keyPressed(KeyEvent)`                                                                                      |
| `BlockEntity#saveAdditional(CompoundTag, Provider)` | `#saveAdditional(ValueOutput)`                                                                              |
| `BlockEntity#loadAdditional(CompoundTag, Provider)` | `#loadAdditional(ValueInput)`                                                                               |
| `SavedData#save(CompoundTag, …)`                    | codec-based `SavedDataType<T>` (§4)                                                                         |
| `IItemHandler` capability                           | **`ResourceHandler<ItemResource>`** (§2) — `IItemHandler` still exists as legacy                            |
| `DirectionProperty`                                 | **gone** — use `EnumProperty<Direction>` (`BlockStateProperties.HORIZONTAL_FACING` is one)                  |
| `Player#displayClientMessage(Component, boolean)`   | **gone** — `ServerPlayer#sendSystemMessage(Component, boolean overlay)`; `overlay = true` is the action bar |
| `BlockBehaviour#onRemove(...)`                      | `#affectNeighborsAfterRemoval(BlockState, ServerLevel, BlockPos, boolean)` (§11)                            |
| `BlockEntityType.Builder`                           | **gone** — construct `new BlockEntityType<>(factory, Block...)` directly (§6)                               |
| `source -> source.hasPermission(int)`               | `.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))` — levels are now `PermissionCheck`          |
| `PacketDistributor.sendToServer`                    | **`ClientPacketDistributor.sendToServer`** (`net.neoforged.neoforge.client.network`)                        |
| `Minecraft#screen`                                  | moved onto `net.minecraft.client.gui.Gui`                                                                   |
| `Items.COPPER_BLOCK` (an `Item`)                    | a **`WeatheringCopperCollection<Item>`** — `.weathering().unaffected()` for the plain block                 |
| `ItemStack#getItemHolder()`                         | **`ItemStack#typeHolder()`** — returns `Holder<Item>`; `is(Predicate<Holder<Item>>)` sits beside it          |
| `RegistryAccess#registryOrThrow`                    | **`lookupOrThrow`** (`lookup` for the `Optional` form) — §38                                                 |
| `net.minecraft.resources.RegistryCodecs`            | **`net.minecraft.core.RegistryCodecs`** — `homogeneousList(Registries.ITEM)` for a tag-or-list `HolderSet`   |

## 2. Item transfer — the single biggest change

`net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK` is
`BlockCapability<ResourceHandler<ItemResource>, @Nullable Direction>`. The old `IItemHandler`
capability is gone from `Capabilities`; `net.neoforged.neoforge.items.IItemHandler` remains only as
a legacy shim (`ItemResourceHandlerAdapter` bridges it). **Vanilla Storage targets
`ResourceHandler<ItemResource>` throughout.**

### `ResourceHandler<T extends Resource>` (`net.neoforged.neoforge.transfer`)

```java
int  size();
T    getResource(int index);
long getAmountAsLong(int index);          // + getAmountAsInt (non-extendable)
long getCapacityAsLong(int index, T res); // + getCapacityAsInt
boolean isValid(int index, T resource);
int insert (int index, T res, int amount, TransactionContext tx);
int insert (           T res, int amount, TransactionContext tx);   // default: scans all indices
int extract(int index, T res, int amount, TransactionContext tx);
int extract(           T res, int amount, TransactionContext tx);
static <T extends Resource> Class<ResourceHandler<T>> asClass();    // for capability declarations
```

Amounts are `int` on insert/extract and `long` on query. `size()` is a slot count.

### `ItemResource` (`…transfer.item.ItemResource`)

An immutable item + components value type — **it implements `equals`/`hashCode` over
`ItemStack.isSameItemSameComponents` / `hashItemAndComponents`**, which makes it the correct key for
the network item index. No count is carried; counts live in the handler or in a `ResourceStack<T>`.

```java
ItemResource.EMPTY
ItemResource.of(ItemStack) / of(ItemLike) / of(Holder<Item>) / of(ItemLike, DataComponentPatch)
ItemResource.CODEC, OPTIONAL_CODEC, STREAM_CODEC
boolean isEmpty() / matches(ItemStack) / is(ItemLike) / test(Predicate<ItemStack>)
ItemStack toStack(int count) / toStack()
int getMaxStackSize();  Component getHoverName();  DataComponentMap getComponents()
```

### Transactions (`…transfer.transaction`)

`Transaction implements AutoCloseable, TransactionContext`, and `TransactionContext` is a sealed
interface permitting only `Transaction`.

- `Transaction.openRoot()` — no parent.
- `Transaction.open(@Nullable TransactionContext parent)` — nested.
- `commit()` keeps the changes; **`close()` without `commit()` rolls back.**
- So _simulation is just an uncommitted transaction_ — this is how routing previews are computed.

```java
// simulate: how much would actually fit?
int fits;
try (Transaction tx = Transaction.openRoot()) {
    fits = handler.insert(resource, amount, tx);
}   // rolled back

// commit for real
try (Transaction tx = Transaction.openRoot()) {
    int moved = handler.insert(resource, amount, tx);
    tx.commit();
}
```

One transaction manager per thread (`TransactionManager.getManagerForThread()`), so transactions
must not cross threads. All routing therefore runs on the server thread.

### Useful helpers

`ResourceHandlerUtil` (`…transfer`):

```java
boolean isEmpty(ResourceHandler<?>) / isFull(handler) / isValid(handler, resource)
int  insertStacking(@Nullable ResourceHandler<T>, T res, int amount, @Nullable TransactionContext)
ResourceStack<T> extractFirst(@Nullable handler, Predicate<T> filter, int amount, @Nullable tx)
int  move(…) / moveStacking(…);  ResourceStack<T> moveFirst(…) / moveFirstStacking(…)
boolean contains(handler, res);  int indexOf(handler, res)
T findExtractableResource(…)
int getRedstoneSignalFromResourceHandler(handler)
```

A `null` transaction argument on these helpers means "open a root transaction and commit it".
`insertStacking` already implements top-up-then-empty _within one handler_ — the network's two-pass
insert (OVERVIEW §5.1) is the same idea one level up, _across_ clusters.

`ItemUtil` (`…transfer.item`): `getStack(handler, index)`,
`insertItemReturnRemaining(handler, stack, …)`.

Wrappers worth knowing: `VanillaContainerWrapper`, `WorldlyContainerWrapper`,
`ItemStacksResourceHandler`, `RangedResourceHandler`, `CombinedResourceHandler`,
`DelegatingResourceHandler`, `VoidingResourceHandler`, `ResourceHandlerSlot` (a `Slot` backed by a
handler — used for our menus).

## 3. Capabilities

```java
Capabilities.Item.BLOCK             // ResourceHandler<ItemResource>, sided by @Nullable Direction
Capabilities.Item.ENTITY            // void-context
Capabilities.Item.ENTITY_AUTOMATION // sided
Capabilities.Item.ITEM              // ItemCapability<…, ItemAccess>
```

`RegisterCapabilitiesEvent` (mod bus):

```java
<T, C> void registerBlock(BlockCapability<T, C>, IBlockCapabilityProvider<T, C>, Block... blocks);
<T, C, BE extends BlockEntity> void registerBlockEntity(
        BlockCapability<T, C>, BlockEntityType<BE>, ICapabilityProvider<? super BE, C, T>);
```

`BlockCapabilityCache.create(capability, ServerLevel, BlockPos, C context)` and the six-arg overload
with `BooleanSupplier isValid` + `Runnable invalidationListener` — **this is the mechanism that lets
the network avoid re-resolving container capabilities per operation**, and the invalidation listener
is what marks a cluster snapshot dirty.

## 4. Saved data (per-level network graph storage)

`SavedData` now holds only the dirty flag; serialization is a `Codec`.

```java
public record SavedDataType<T extends SavedData>(
        Identifier id, Factory<T> factory, Factory<Codec<T>> codecFactory,
        @Nullable DataFixTypes dataFixType) {
    // convenience ctors take Supplier<T> + Codec<T>
    interface Factory<T> { T create(@Nullable ServerLevel level); }
}
```

Access: `serverLevel.getDataStorage()` → `SavedDataStorage`, with
`computeIfAbsent(SavedDataType<T>)`, `get(type)`, `set(type, data)`.

Pattern (from `MapIndex`):

```java
public static final Codec<X> CODEC = RecordCodecBuilder.create(…);
public static final SavedDataType<X> TYPE =
        new SavedDataType<>(VanillaStorage.id("network_graph"), X::new, CODEC);
```

Note `SavedDataType#equals` compares only `id`.

## 5. Block entity serialization

```java
protected void loadAdditional(ValueInput input);
protected void saveAdditional(ValueOutput output);
```

`net.minecraft.world.level.storage.{ValueInput,ValueOutput,TagValueInput,TagValueOutput}`. These are
codec-oriented rather than raw `CompoundTag`, so block entity state should be modelled as codecs.

## 6. Registration (mostly unchanged from 1.21-era NeoForge)

```java
DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
DeferredRegister.Items  ITEMS  = DeferredRegister.createItems(MOD_ID);
DeferredRegister<BlockEntityType<?>> BE = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
DeferredRegister<MenuType<?>>        MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
DeferredRegister.DataComponents      COMPONENTS =
        DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
```

`Blocks#registerBlock(String, Function<BlockBehaviour.Properties, B>, UnaryOperator<Properties>)`
handles the `Properties#setId` bookkeeping; `Items#registerItem(String, Function<Item.Properties, I>,
UnaryOperator<Item.Properties>)` likewise. `Items#registerSimpleBlockItem(String, Supplier<Block>)`
for plain block items.

Menus: `IMenuTypeExtension.create(IContainerFactory<T>)`
(`net.neoforged.neoforge.common.extensions.IMenuTypeExtension`, factory in
`net.neoforged.neoforge.network.IContainerFactory`) — gives the client an extra-data buffer.

**`BlockEntityType.Builder` is gone.** 26.2 constructs the type directly:

```java
new BlockEntityType<>(BlockEntityType.BlockEntitySupplier<T> factory, Block... validBlocks)
new BlockEntityType<>(factory, Set<Block> validBlocks[, boolean onlyOpCanSetNbt])
```

Data components: `DeferredRegister.DataComponents#registerComponentType(String,
UnaryOperator<DataComponentType.Builder<D>>)`, with `Builder#persistent(Codec)`,
`#networkSynchronized(StreamCodec<? super RegistryFriendlyByteBuf, T>)`, `#cacheEncoding()`,
`#ignoreSwapAnimation()`. For an enum component,
`net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs#enumCodec(Class)` returns a
`StreamCodec<B extends FriendlyByteBuf, V>`, which satisfies the `? super RegistryFriendlyByteBuf`
bound.

### Creative tabs

`CreativeModeTab.builder()` (also `builder(Row, int column)`), then `.title(Component)`,
`.icon(Supplier<ItemStack>)`, `.displayItems(...)`, `.build()`, registered through a
`DeferredRegister<CreativeModeTab>` on `Registries.CREATIVE_MODE_TAB`. NeoForge adds an overload
`displayItems(Collection<? extends Holder<? extends ItemLike>>)` that takes a
`DeferredRegister#getEntries()` directly — the tab then cannot drift out of sync with the item
registry, and `Items.AIR`/feature-disabled entries are filtered for you. It overrides any other
`displayItems` call on the same tab.

### Tags

`TagKey.create(ResourceKey<? extends Registry<T>> registry, Identifier location)`; `BlockTags.create`
and `ItemTags.create` are public NeoForge-added shorthands for the same thing.

## 7. Networking (unchanged)

Mod bus `RegisterPayloadHandlersEvent` → `event.registrar("1")` → `PayloadRegistrar` with
`playToClient(type, streamCodec, handler)`, `playToServer(…)`, `playBidirectional(…)`,
`.executesOn(HandlerThread)`, `.optional()`. Handlers get `IPayloadContext`
(`player()`, `enqueueWork(Runnable)`, `reply(payload)`, `flow()`).

## 8. GUI rendering — retained mode

Screens no longer draw immediately; they _extract render state_. Override the `extract*` methods and
submit through `GuiGraphicsExtractor`:

```java
@Override
public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
    super.extractBackground(graphics, mouseX, mouseY, a);
    graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0F, 0F, imageWidth, imageHeight, 256, 256);
}
```

`GuiGraphicsExtractor` essentials:

```java
int guiWidth() / guiHeight();  Matrix3x2fStack pose();      // pushMatrix/translate/popMatrix
void nextStratum();                                          // new depth layer (above previous)
void enableScissor(int x0,int y0,int x1,int y1) / disableScissor()
void fill(int x0,int y0,int x1,int y1,int argb) / fillGradient(…) / outline(…)
void horizontalLine(…) / verticalLine(…)
void text(Font, Component|String|FormattedCharSequence, int x, int y, int color[, boolean shadow])
void centeredText(Font, …) / textWithWordWrap(…) / textWithBackdrop(…)
void blit(RenderPipeline, Identifier, int x, int y, float u, float v, int w, int h, int texW, int texH)
void blitSprite(RenderPipeline, Identifier, int x, int y, int w, int h[, int color])
void item(ItemStack, int x, int y[, int seed]) / fakeItem(…) / itemDecorations(Font, ItemStack, x, y[, String count])
void setTooltipForNextFrame(…)          // many overloads, incl. Font + List<Component>
```

Pipelines come from `net.minecraft.client.renderer.RenderPipelines` (e.g. `GUI_TEXTURED`).

`AbstractContainerScreen` hooks: `extractBackground`, `extractContents`, `extractLabels`,
`extractSlot`, `extractSlots`, `extractTooltip`, `renderSlotContents`, plus `containerTick()`.
Input: `mouseClicked(MouseButtonEvent, boolean)`, `mouseDragged(MouseButtonEvent, double, double)`,
`mouseReleased(MouseButtonEvent)`, `mouseScrolled(double, double, double, double)`,
`keyPressed(KeyEvent)`.

## 9. Misc confirmed

- `@Mod(MOD_ID)` constructor injection of `IEventBus` / `ModContainer` — unchanged.
- `ModConfigSpec` / `ModConfigEvent` / `modContainer.registerConfig(ModConfig.Type…, SPEC)` — unchanged.
  `Builder#configure(Function<Builder, T>)` returns an **`org.apache.commons.lang3.tuple.Pair`**, not
  Mojang's `Pair`. `ConfigValue#get()` caches its value until a reload clears it, so hot paths may read
  config values directly rather than snapshotting them.
- Config screen: `container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new)`.
  With no explicit `.translation(...)`, the screen derives label keys as
  `<modid>.configuration.<leafKey>` (sections included) and the tooltip as that key plus `.tooltip`,
  falling back to the entry's `.comment(...)` text when the tooltip key is absent. Leaf keys are not
  namespaced by section, so they must be unique across the whole spec.
- Client-only entrypoint: a second `@Mod(value = MOD_ID, dist = Dist.CLIENT)` class.
- `com.mojang.logging.LogUtils.getLogger()` for the mod logger.
- Java **25** language level; NeoForge is annotated with `org.jspecify.annotations.Nullable`.

## 11. Block lifecycle, and one ordering trap

```java
protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston);
protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston);
```

`affectNeighborsAfterRemoval` is called from `ServerLevel#updateNeighboursOnBlockSet`, and **only when the block
actually changed** (`!oldState.is(newBlock)`), so a pure blockstate edit does not reach it.

**The trap:** replacing one of your blocks with _another_ of your blocks at the same position fires
**both** hooks for that position. If the placement hook refuses to re-add an occupied position and the removal
hook then deletes it, the position vanishes from your own bookkeeping while the block is plainly still there —
silently, and only for block-to-block swaps, so air-to-block tests all pass. Vanilla Storage handles it by
making placement treat an occupied position as a _role change_ rather than a new node, and by having the removal
hook re-read the world (`level.getBlockState(pos).getBlock() instanceof …`) instead of trusting the hook. Both
halves together are order-independent.

## 12. Data generation

`GatherDataEvent` is **split by side**: `GatherDataEvent.Client` for models/blockstates (they touch
`net.minecraft.client.data.models`, so they must never be reachable from a dedicated server) and
`GatherDataEvent.Server` for tags, recipes and loot. ModDevGradle needs a run per side —
the MDK ships only `clientData()`, so a `serverData()` run has to be added or half the providers never fire
(silently: the log simply lists fewer providers).

- **Models**: extend `net.minecraft.client.data.models.ModelProvider(PackOutput, modId)` and override
  `registerModels(BlockModelGenerators, ItemModelGenerators)`. Blockstates go through
  `MultiVariantGenerator.dispatch(block).with(PropertyDispatch.initial(prop).generate(...))`, adding
  `PropertyDispatch.modify(prop).select(value, BlockModelGenerators.Y_ROT_90)` for rotations. Models come from
  `ModelTemplates.CUBE_ALL.createWithSuffix(block, suffix, textureMapping, blockModels.modelOutput)`.
  `TextureMapping#put` takes a **`Material`**, not an `Identifier` — build one with
  `TextureMapping.getBlockTexture(block, suffix)`.
- **Tags**: `TagAppender#add` takes **`ResourceKey<T>`**, not the object — `block.builtInRegistryHolder().key()`.
  NeoForge's `BlockTagsProvider`/`ItemTagsProvider` constructors are `(output, lookupProvider, modId)`, and
  `GatherDataEvent#createBlockAndItemTags` wires the block-tag lookup into the item provider.
- **Recipes**: extend `RecipeProvider` (`buildRecipes()`) plus a `RecipeProvider.Runner` subclass.
  **`RecipeBuilder#save(output, String)` resolves the id in the `minecraft` namespace**, which files your
  recipes under `data/minecraft/` — pass `ResourceKey.create(Registries.RECIPE, yourId)` instead.
  `shaped(category, ItemStackTemplate)` accepts a result with a `DataComponentPatch`, which is how a recipe can
  produce an item carrying components.
- **Loot**: `LootTableProvider(output, requiredTables, List.of(new SubProviderEntry(factory, paramSet)), registries)`
  with a `BlockLootSubProvider`. A custom `LootItemConditionalFunction` needs a `MapCodec` registered under
  `Registries.LOOT_FUNCTION_TYPE`; `commonFields(instance).apply(instance, ctor)` is the no-extra-fields form.
- Data pack format for 26.2 is **107**, and above format 81 a `pack.mcmeta` declaring only `pack_format` is
  rejected — `min_format` and `max_format` are mandatory.

## 10. Build environment gotchas

- Gradle's **configuration cache must be off**: `:createMinecraftArtifacts` cannot serialize its
  `artifactManifestEntries` set (`org.gradle.configuration-cache=false` in `gradle.properties`).
- `org.gradle.jvmargs=-Xmx1G` from the MDK is too small once decompiled sources are being recompiled;
  this project uses `-Xmx4G`.
- NeoForge **26.2.0.64 appears in the maven version index but has no published pom** — 26.2.0.63 is
  the newest resolvable build. Probe with
  `curl -sI https://maven.neoforged.net/releases/net/neoforged/neoforge/<v>/neoforge-<v>.pom`.
- **The checkout path must be ASCII.** With a non-ASCII character in the project path (the repo
  originally sat under `…\Modéa\Vanilla Storage`), Gradle hands the test worker a classpath that the
  worker cannot resolve, and every test fails with `ClassNotFoundException` on the project's _own_
  classes while dependencies out of the Gradle cache load fine. Compilation and `:build` are
  unaffected, which makes it look like a test-framework problem rather than a path problem. The repo
  therefore lives at an accent-free path.
- `neoForge.unitTest.enable()` (the FML-backed JUnit harness) needs JUnit to match the BOM that
  `net.neoforged.fancymodloader:junit-fml` imports — **5.13.4** for NeoForge 26.2.0.63. Even then, FML
  reported a null `VersionInfo.mcVersion()` in that harness here, so this project does not use it:
  pure-logic code is written Minecraft-free and tested with plain JUnit, and invariants that must be
  checked against real Minecraft classes are asserted at mod construction instead (see
  `PackedPosSelfCheck`).
- `fastutil` reaches `main` only transitively through the Minecraft artifact, so the test source set
  declares it explicitly. Keep `fastutil_version` equal to what the compile classpath resolves
  (**8.5.18** for 26.2).

## 13. GUI, menus and networking — read while building the terminal and hub screens

Everything here was checked against the decompiled sources while writing `TerminalScreen`, `HubScreen` and the
sync payloads. §1's rename table stands; these are the details that only bite once you actually draw something.

### Screens

- **`Screen#hasShiftDown()` is gone.** It is now an instance method on `Minecraft`
  (`Minecraft.getInstance().hasShiftDown()`, or `this.minecraft.hasShiftDown()` inside a screen). Input events
  carry it too: `MouseButtonEvent` and `KeyEvent` both implement `InputWithModifiers`, which has
  `hasShiftDown()` / `hasControlDown()` / `hasAltDown()` — prefer the event's answer inside a handler, since it
  is the modifier state of _that_ click rather than of the current frame.
- **`AbstractContainerScreen#getSlotUnderMouse()` is deprecated for removal** (since 26.1.2). Use
  `getHoveredSlot()`.
- **The draw order is `extractBackground` → `extractRenderState`.** `extractBackground(GuiGraphicsExtractor,
int, int, float)` lives on `Screen` and is called _before_ `extractRenderState`; `AbstractContainerScreen`
  does not override it, and vanilla container screens (see `ContainerScreen`) blit their panel there. There is
  no `renderBg`.
- **`extractLabels` runs inside a translated pose.** `extractContents` does
  `pose().translate(leftPos, topPos)` around `extractLabels` and `extractSlots`, so anything drawn from
  `extractLabels` is in GUI-relative coordinates while the `mouseX`/`mouseY` it is handed are absolute.
  `extractTooltip` runs _outside_ that translation, which is where tooltips for hand-drawn regions belong.
  `enableScissor` takes screen coordinates whichever pass it is called from.
- No custom background texture is needed: `container/slot` is a vanilla GUI sprite
  (`Identifier.withDefaultNamespace("container/slot")`, 18×18 via `blitSprite`), and the classic panel is three
  `fill`s plus `horizontalLine`/`verticalLine` bevels.
- Screens are bound to menus on the mod bus: `RegisterMenuScreensEvent#register(MenuType, ScreenConstructor)`.

### Menus

- `AbstractContainerMenu#addStandardInventorySlots(Container, left, top)` places the three inventory rows at
  `top`, `top + 18`, `top + 36` and the hotbar at `top + 58`. `Inventory implements Container`, so it is passed
  directly. Total block height is 76.
- `containerId` is a **public final field**, not a getter — which is what makes "is this packet for the menu the
  player actually has open" a one-line check.
- `broadcastChanges()` is called once per tick per open menu from `ServerPlayer`, and is the natural place to
  drive a delta stream from.
- Opening with extra data: NeoForge's `IPlayerExtension#openMenu(MenuProvider, BlockPos)` is a shorthand for
  `openMenu(provider, buf -> buf.writeBlockPos(pos))`, matching an `IContainerFactory` client constructor that
  reads a `BlockPos` first.

### Stream codecs

- `ByteBufCodecs.idMapper(IntFunction<T>, ToIntFunction<T>)` is the compact way to put an enum on the wire.
- `ComponentSerialization.TRUSTED_STREAM_CODEC` for a `Component` in a server-to-client payload.
- `StreamCodec.composite` tops out at six components; past that, write `StreamCodec.of(encoder, decoder)` by
  hand rather than nesting. It also **starts at one** — verified in the decompiled
  `net/minecraft/network/codec/StreamCodec.java`, whose first overload takes a single codec, getter and a plain
  `Function` constructor. A one-field payload therefore needs neither a hand-written codec nor a filler field;
  `StreamCodec.unit` remains the answer for a record with no fields at all.
- **`Component.translatable` is not `String.format`.** Minecraft's translation formatting understands `%s` and
  `%1$s` only — a `%.3f` in a language file will not do what you expect. Format the number yourself and pass
  the string.

### Item transfer, in practice

- `PlayerInventoryWrapper.of(player).insert(resource, amount, transaction)` is the correct "give this to the
  player" path, and it respects hotbar-first placement.
- Simulation really is just an uncommitted transaction (§2), so a preview and the operation it previews can be
  literally the same method with a boolean.

## 14. Data generation — the trap that silently deletes your models

`GatherDataEvent` is split by side (§12), so client and server generation are two separate Gradle runs. **They
must not share an `--output` directory.** NeoForge's `HashCache` deletes every previously generated file under
its output root that the current run did not produce, and it does not know that the other side's providers
exist — so whichever run went last wipes the other's output. The failure is completely silent: the log line
reads `removed stale: 57` and looks like tidying, `gradlew build` succeeds, and the mod loads with
`Missing model for variant` warnings buried in the client log.

This project therefore generates into two roots, both registered as resource source directories:

```groovy
sourceSets.main.resources {
    srcDir('src/generated/client')   // models, blockstates, item models
    srcDir('src/generated/server')   // recipes, loot tables, tags
}
```

with each run pointed at its own. After the change both runs report `removed stale: 0`, which is the tell that
they are no longer fighting.

## 15. JEI on 26.2

- Maven `https://maven.blamejared.com/`, group `mezz.jei`. For Minecraft 26.2 the artifacts are
  `jei-26.2-neoforge-api` (compile-only) and `jei-26.2-neoforge` (runtime), version **30.9.0.57** at the time of
  writing. Note the artifact id carries the Minecraft version and the version number does not.
- A plugin is a class annotated `@JeiPlugin` implementing `IModPlugin`; JEI finds it by scanning, so nothing in
  the mod needs to reference it and a soft dependency stays genuinely soft.
- For a screen whose contents are not vanilla `Slot`s, implement
  `IGuiContainerHandler#getClickableIngredientUnderMouse(IClickableIngredientFactory, T, double, double)` and
  build the result with
  `factory.createBuilder(stack).buildWithArea(x, y, w, h)`. Without it, JEI's recipe keys do nothing over your
  grid.
- Search sync is `IJeiRuntime#getIngredientFilter()` with `setFilterText` / `getFilterText`; there is no change
  callback, so the other direction has to be polled.
- **Known dev-environment noise:** JEI 30.9.0.57 logs
  `Caught an error from mod plugin: … NeoForgeGuiPlugin` with a `ClassNotFoundException` for
  `ContainerScreenEvent$Render$Foreground` against NeoForge 26.2.0.63. That is JEI's own plugin against a newer
  NeoForge than this one, not a fault in ours — our handler registers cleanly in the same run.

## 16. `ModConfigSpec.defineInList` + `List.of` is a crash

`ModConfigSpec.correct()` (NeoForge 26.2.0.63, `ModConfigSpec.java:255`) calls each value spec's validator with
the raw config value for the key — and passes **`null` when the file on disk does not have that key at all**,
because that is how it decides whether to add the default:

```java
final Object configValue = configMap.get(key);          // null when the key is missing
final CorrectionAction action = configValue == null ? CorrectionAction.ADD : CorrectionAction.REPLACE;
...
if (!valueSpec.test(configValue)) { ... }               // test(null)
```

`defineInList(path, default, acceptableValues)` builds its validator as `acceptableValues::contains`
(`ModConfigSpec.java:393`). `List.of(...).contains(null)` throws `NullPointerException`, so **any config file
written before a `defineInList` entry was added crashes the server in its tick loop on the next load**, with a
stack trace that names only NeoForge and `ImmutableCollections`. It cost this project a world that would not
open at all.

Verified null-safe by contrast:

- `define(path, defaultValue)` → validator is `o -> o != null && defaultValue.getClass().isAssignableFrom(o.getClass())`.
- `defineInRange(...)` → `Range.test` starts with an `instanceof` and returns false for null.

So the rule is: **never `defineInList`**. Use `define(path, default, predicate)` with a predicate that answers
false for null, and derive the accepted set from the enum it stands for — `defineInList` records nothing beyond
the validator anyway, so nothing is lost.

## 17. Beacons, for the Beacon Uplink (§4.11)

- `BeaconBlockEntity.levels` is **private with no getter**, so "is this a full four-layer pyramid" has to be
  re-derived. The walk is `updateBase(level, x, y, z)`: for `step` in 1..4, every position in the
  `(2*step+1)²` square at `y - step` must be in `BlockTags.BEACON_BASE_BLOCKS`, stopping at the first layer that
  is not. 164 block reads for a full pyramid. The alternative was an access transformer for one private int.
- `getBeamSections()` **is** public and returns an empty list when `levels == 0` _or_ when the beam is
  obstructed (`tick` clears `checkingBeamSections` at the first block with `getLightDampening() >= 15`). So
  "beacon lit and unobstructed" is exactly `!getBeamSections().isEmpty()`, on the server as well as the client.
- Vanilla itself only recomputes the pyramid every 80 ticks (`level.getGameTime() % 80L == 0L`), which is a
  useful upper bound on how fresh anyone else's answer can be either.
- Finding the beacons near a position: `LevelChunk#getBlockEntities()` is public and returns
  `Map<BlockPos, BlockEntity>`, and `level.getChunkSource().getChunkNow(cx, cz)` is the loaded-only lookup that
  cannot force-load. A 16-block radius touches at most 3×3 chunks, which is far cheaper than the 35,937 block
  reads a cube of `getBlockState` would be.

## 18. `Ingredient.getValues()` throws for a modded ingredient

`Ingredient` on 26.2 holds either a `HolderSet<Item>` or a NeoForge `ICustomIngredient`, and the accessors split
along that line:

```java
public HolderSet<Item> getValues() {
    if (isCustom()) throw new IllegalStateException("Cannot retrieve values from custom ingredient!");
    return this.values;
}

@Deprecated
public Stream<Holder<Item>> items() {          // resolves and caches ICustomIngredient#items()
    if (this.customIngredient != null) return updateCustomIngredientValues().stream();
    return this.values.stream();
}
```

So **`getValues()` is unusable on any code path that walks recipes it did not write.** One custom ingredient
anywhere in the loaded recipe set — Sophisticated's upgrade recipes, anything component-sensitive, anything a
pack added — makes the whole walk throw. It crashed the server on opening the Salvage Bench, because the bench
asks what an item cost to craft and that builds an index over every loaded recipe; the report was "crashes on
open when the salvageable items are unenchanted", which is simply "when there is something for it to resolve".

`items()` is the accessor that answers for both kinds. Its `@Deprecated` is advice to prefer `test(ItemStack)`
where a predicate will do, and it does not apply to "list the candidates for this slot" — there is no
non-deprecated accessor for that. `vstorage.crafting.Ingredients#itemsOf` is the one wrapper, with the
suppression and the reasoning in one place.

Related: `isSimple()` is false for a custom ingredient that filters on components, so _membership of that list is
not the same question as acceptance_. Use `test` when the question is "will this exact stack do".

## 19. Chunk tickets, and two 26.2 renames found while wiring them up

Force-loading through NeoForge, verified against 26.2.0.63:

- `TicketController` is a record of `(Identifier id, @Nullable LoadingValidationCallback callback)`, registered
  from the **mod bus** on `RegisterTicketControllersEvent`. A controller that is not registered has all of its
  saved tickets discarded on world load and throws `IllegalArgumentException` on use, so registration has to
  happen in the mod constructor, not lazily.
- `forceChunk(ServerLevel, BlockPos owner, int chunkX, int chunkZ, boolean add, boolean forceNaturalSpawning)`.
  Tickets are **persisted by NeoForge**, keyed by owner — a block position or an entity UUID. The last flag is
  natural mob spawning, not whether the chunk ticks: a forced chunk gets block-entity ticks either way, which is
  what makes a held beacon keep updating its beam.
- `LoadingValidationCallback` is the hook for stale tickets: it receives a `TicketHelper` whose
  `getBlockTickets()` / `getEntityTickets()` maps can be walked and dropped with `removeAllTickets(owner)`.
  Dropping everything on load and letting the mod re-add what it still wants is simpler than trying to validate,
  and it cannot leave a chunk loaded with nothing to explain it.

Two renames, both of which compile-fail rather than misbehave, so they are cheap to find but worth writing down:

- `ChunkPos.asLong(int, int)` → **`ChunkPos.pack(int, int)`** (and `pack(BlockPos)`). `getX(long)` / `getZ(long)`
  are unchanged.
- `ResourceKey#location()` → **`ResourceKey#identifier()`**, in keeping with `ResourceLocation` → `Identifier`.

## 20. Menus of somebody else's block, for the Tool Link (§4.10)

Verified against the 26.2 sources while building the Tool Link.

**Finding a station's menu.** `BlockStateBase#getMenuProvider(Level, BlockPos)` is public and delegates to
`BlockBehaviour#getMenuProvider(BlockState, Level, BlockPos)`, which returns `null` by default. Two shapes cover
everything:

- `BaseEntityBlock` overrides it as `level.getBlockEntity(pos) instanceof MenuProvider mp ? mp : null` — that is
  how a furnace, a brewing stand, a beacon and every chest answer.
- Blocks with no block entity return a `SimpleMenuProvider` of their own — the anvil, the grindstone, the
  stonecutter, the loom, the cartography and smithing tables, the crafting table.

So "does this block have a screen" is one call and needs no list of supported stations, which is what makes
§4.10's open-ended rule implementable rather than aspirational. `player.openMenu(provider)` then opens the real
vanilla menu against the real position, so an enchanting table still counts its own bookshelves.

**The distance check cannot be intercepted.** Both paths end in the same place:

```java
// AbstractContainerMenu
protected static boolean stillValid(ContainerLevelAccess access, Player player, Block block) {
    return access.evaluate((level, pos) ->
        !level.getBlockState(pos).is(block) ? false : player.isWithinBlockInteractionRange(pos, 4.0), true);
}
// Container
static boolean stillValidBlockEntity(BlockEntity be, Player player, float buffer) { ... player.isWithinBlockInteractionRange(...) }
```

`Player#isWithinBlockInteractionRange` is `new AABB(pos).distanceToSqr(getEyePosition()) < range²` where the
range is `getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE)`. There is no event, no capability and no
NeoForge patch on any of it, and `stillValid` is polled from `ServerPlayer#doTick`, so a remote menu opened
without doing something about this closes on the next tick.

**Hence the attribute, and hence the ceiling.** `Attributes.BLOCK_INTERACTION_RANGE` is
`new RangedAttribute("attribute.name.block_interaction_range", 4.5, 0.0, 64.0)`, and `AttributeInstance` sanitises
its value against that maximum — so a transient modifier can buy at most 64 blocks of reach however large the
amount is. The modifier API is `instance.addTransientModifier(new AttributeModifier(Identifier id, double amount,
Operation.ADD_VALUE))` and `instance.removeModifier(Identifier)`; keying by id means a second grant replaces the
first rather than stacking.

`PlayerContainerEvent.Close` is the hook that fires for every way a menu ends — escape, death, disconnect, or
another menu opening on top — which is the only place a grant on somebody else's menu can be given back.

**Two more renames in the same family**, found putting a button on somebody else's screen:
`AbstractContainerScreen#getGuiLeft()` / `getGuiTop()` are deprecated for removal since NeoForge 26.1.2 in favour
of **`getLeftPos()` / `getTopPos()`** (and `getSlotUnderMouse()` in favour of `getHoveredSlot()`). They still
compile, with a warning, so this one is easy to leave behind by accident.

## 21. Sophisticated Core's upgrade API — spike S1, and the answer to §9.1

**The spike's question was "can a third-party upgrade add a GUI region, or do we need a shim per major
version?". The answer is yes, cleanly, with no shim** — and the mechanism is public, keyed by _our_ item's
registry id, and needs no cooperation from Sophisticated at all. Read against
`sophisticatedcore-26.2-1.4.101.2276.jar`, which is the module both Backpacks and Storage depend on, so one
integration covers both, and re-checked unchanged against `1.4.102.2285` — every signature below is
byte-identical across that bump, which is one data point for how stable this surface is.

**Read the source, not the jar.** `https://github.com/P3pp3rF1y/SophisticatedCore`, branch `26.2`, raw files
over `curl`. Everything below was first worked out with `javap` against the shipped jar and that was a mistake
worth recording: the signatures were right and the _behaviour_ was not visible, because what decides whether an
upgrade can be installed is a chain of silent early-returns across `StorageContainerMenuBase#clicked`,
`StorageUpgradeSlot#mayPlace`, `needsSlotsThatAreOccupied` and `StorageScreenBase#getHoveredSlot` — methods
there is no reason to disassemble until you have already read the ones around them. Use `javap` to confirm the
installed build matches the source, not to learn what the code does.

There is no maven of the author's, but **Modrinth exposes every published file under a maven layout**:
`https://api.modrinth.com/maven`, group `maven.modrinth`, artifact = project slug, version = the version
string. `maven.modrinth:sophisticated-core:26.2-1.4.101.2276` resolves, and a distribution jar is a usable
compile classpath entry as it ships because a NeoForge mod jar is already compiled against official mappings.

### The four pieces of an upgrade

| Piece           | Type                                      | What it must do                                                                                                     |
| --------------- | ----------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| the item        | `UpgradeItemBase<W>` (which is an `Item`) | return a shared `UpgradeType<W>` from `getType()`, plus `getUpgradeConflicts()`                                     |
| its state       | `UpgradeWrapperBase<W, I>`                | ctor `(IStorageWrapper, ItemStack, Consumer<ItemStack>)`; `protected upgrade` is the stack, `save()` writes it back |
| the menu part   | `UpgradeContainerBase<W, C>`              | ctor `(Player, int, W, UpgradeContainerType<W, C>)`, plus `handlePacket(CompoundTag)`                               |
| the screen part | `UpgradeSettingsTab<C>`                   | ctor `(C, Position, StorageScreenBase<?>, Component title, Component closedTooltip)`, plus `moveSlotsToTab()`       |

Registration is two calls, and **both registries are plain `HashMap`s with no synchronisation**, so both belong
in `event.enqueueWork` from a setup listener:

```java
UpgradeContainerRegistry.register(Identifier, UpgradeContainerType<W, C>);   // common
UpgradeGuiManager.registerTab(UpgradeContainerType<W, C>, factory);          // client
```

**The registry key is the upgrade item's own registry name.** `UpgradeContainerRegistry.instantiateContainer`
does `BuiltInRegistries.ITEM.getKey(wrapper.getUpgradeStack().getItem())` and looks that up, so
`vstorage:backpack_terminal_upgrade` is the key and there is no allow list to be added to. `UpgradeGuiManager`
also has `registerInventoryControl`, which is how the Crafting Upgrade draws a 3×3 in the storage screen's own
inventory area; a tab was the right shape for §9.1's strip.

### Details that cost time

- **`IUpgradeCountLimitConfig` is required by the item's constructor**, not optional:
  `getMaxUpgradesPerStorage(String storageType, Identifier upgradeId)` and
  `getMaxUpgradesInGroupPerStorage(String, UpgradeGroup)`. A constant implementation returning 1 is fine.
  `getUpgradeGroup()` defaults to `UpgradeGroup.NONE`, whose `isSolo()` short-circuits the group limit, so there
  is no NPE waiting there.
- **The tab's icon is built for you** from the upgrade container's stack — the `UpgradeSettingsTab` constructor
  passes a lambda over the container down to `SettingsTabBase`. You supply a title and a closed-state tooltip and
  nothing else.
- **An open tab is sized from its `hideableChildren`**, in `refreshOpenTabDimension`, and the open size is
  `openTabDimension` (a protected field). So anything you draw has to be a child widget added with
  `addHideableChild`, or the panel is the wrong size and clicks fall through to the slots behind it.
- **`UpgradeSettingsTabControl` is anchored at `new Position(leftPos + imageWidth, topPos + 4)`** — the upgrade
  tabs are on the **right** of the storage screen and fly out rightwards. (The _settings_ tabs are the ones on the
  left.) Sophisticated's own tabs place their controls at `(x + 3, y + 24)`.
- **Widget coordinates are absolute screen coordinates** and `WidgetBase#actuallyExtractRenderState` computes
  `isHovered` from raw `mouseX/mouseY` against them, so there is no pose translation to trip over — which also
  means no `enableScissor` trap of the kind that cost the Hub screen a round (§13).
- **`TextBox` takes its size in the constructor and exposes no setter.** `WidgetBase#updateDimensions` is
  protected, so a two-line subclass is the whole fix for a resizable one.
- **`CompoundTag` accessors return `Optional`** here as everywhere in 26.2: `tag.getInt("k")` is
  `Optional<Integer>`.
- **Memory slots are a settings category, not a stack property.**
  `wrapper.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class).getSlotIndexes()` is the set of slot
  indexes a pack has claimed, which is what §7's "deposits everything except what the backpack's own memory slots
  claim" actually means. `InventoryHandler` gives `size()`, `getInternalStack(int)`, `setStackInSlot(int,
ItemStack)` and `isSlotAccessible(int)`.
- **`StorageContainerMenuBase#getUpgradeContainers()`** returns `Map<Integer, UpgradeContainerBase<?,?>>`, which
  is how the server finds our upgrade in whatever pack the player has open — the security seam for a payload with
  no container id of its own.

### Full crafting window: native right toggle, left contents

Rechecked against Core `26.2-1.4.102.2285` and branch `26.2` for cellar `a9cc7586`:

- `CraftingUpgradeItem`, `CraftingUpgradeWrapper` and `CraftingUpgradeContainer` provide nine persistent inputs
  and a result. The wrapper stores them in `ModCoreDataComponents.LENIENT_CONTAINER` on the upgrade stack.
  Override `extractFromStorageOrPlayer(Player, ItemStack)` to source automatic refill from the linked network.
- The crafting container implements `ICraftingContainer`; Core handles recipe execution, remainders, bounded
  shift-crafting and its recipe-viewer interface. Its self generic remains `CraftingUpgradeContainer`, so our
  registry type uses Core's wrapper/container generic parameters even though the factory returns our subclass.
- Slots are positioned relative to `screen.getLeftPos()/getTopPos()`, while widgets use absolute coordinates.
  Core already removes `final` from `Slot.x/y`; our access transformer repeats those two rules for compilation.
- Keep the inherited item button at the constructor's native `Position` when moving an open window left.
  Draw the right tab frame separately and include both regions in `isMouseOver`. Keep native row Y bounds for
  Core's coverage calculation and return the left window from `getTabRectangle` for outside-click checks.
- `ScreenEvent.Init.Post.addListener` installs a root `ContainerEventHandler` reaching the live native tabs.
  Core's screen otherwise rejects the right-hand parent before discovering left children. Its click handler
  must return false when the tab has not handled a widget click, leaving real crafting slots to the menu.
- `SlotSuppliedHandler` caches its returned stack. Headless tests must broadcast between simulated input
  packets, as the real server does, before testing subsequent crafting clicks.
- The full left window uses the existing `TerminalGeometry` card/grid/crafting coordinates rather than Core's
  small tab layout. Its independent height and both detached rails are fitted by Minecraft-free
  `BackpackTerminalLayout`; only the ten real crafting slots move with it.
- **Core `TextBox` does not handle mouse clicks.** Its 26.2 source forwards rendering and keyboard input to a
  private vanilla `EditBox`, but inherits `GuiEventListener.mouseClicked`, which returns false. A root listener
  alone therefore cannot focus it. The terminal wraps an `EditBox` in `WidgetBase` and forwards focus, click,
  drag, key, character and preedit events. The signatures were checked against the cached Minecraft 26.2
  `EditBox.java` and `GuiEventListener.java`, including `onClick(MouseButtonEvent, boolean)` for caret placement
  and double-click selection. Non-search clicks clear focus without consuming the native slot gesture.

### One thing the verifier will punish you for

A soft dependency is not "guard the call site". **The JVM verifies a whole class when it loads it**, and
verification resolves the types a method's bytecode assigns between — so a single method mentioning
`UpgradeItemBase` makes its _whole class_ unloadable without Sophisticated, however carefully the call is
guarded. The guard therefore has to live in a class whose every method verifies against vanilla types only, with
each Sophisticated-typed member behind a static call whose descriptor is vanilla (`vstorage.compat.sophisticated`
splits exactly this way, and again on the dist line for `UpgradeGuiManager`, which reaches
`AbstractContainerScreen`).

## 22. `TagAppender#addOptional` takes a `ResourceKey`, not an `Identifier`

`TagsProvider#tag` returns `TagAppender<T>`, whose optional-entry method is `addOptional(ResourceKey<T>)` —
which reads oddly for an entry whose whole point is that the item may be absent, but nothing resolves the key at
generation time, so `ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("othermod", "thing"))`
is the way to name a foreign item from datagen. Useful whenever a recipe has to reference a soft dependency's
item: an `Ingredient` needs the item to exist, a tag entry is a string.

## 23. Gametests are data-driven in 26.2, and `TestFunctionLoader` is unusable from a mod

There is no `@GameTest` annotation any more. A test is two halves that have to agree on an id:

- a `Consumer<GameTestHelper>` in the `Registries.TEST_FUNCTION` registry, and
- a datapack `data/<ns>/test_instance/<name>.json` naming it:

```json
{
    "type": "minecraft:function",
    "environment": "minecraft:default",
    "function": "vstorage:insert_rejects_when_full",
    "max_ticks": 40,
    "setup_ticks": 2,
    "structure": "minecraft:empty",
    "required": true
}
```

`minecraft:empty` is a real shipped structure, which is what lets a test build its own world out of
`helper.setBlock` calls instead of checking a template NBT into the repo. The full field list is
`TestData.CODEC`: `environment` and `structure` and `max_ticks` are required, and `setup_ticks`, `required`,
`rotation`, `manual_only`, `max_attempts`, `required_successes`, `sky_access` and `padding` are optional.

**`TestFunctionLoader.registerLoader` looks like the entry point and cannot work from a mod.**
`Registries.TEST_FUNCTION` is a _simple_ registry, and `BuiltInRegistries` bootstraps it from its own static
initialiser (`registerSimple(Registries.TEST_FUNCTION, BuiltinTestFunctions::bootstrap)`), which calls
`runLoaders` there and then — long before any mod constructor runs. A loader registered from a mod therefore
arrives after the only call that would have read it, and the symptom is the tests being _found_ and then failing
with `Trying to access missing test function`. Use a `DeferredRegister` against the same registry key instead;
NeoForge's register event fires after that bootstrap.

`TestFunctionLoader` is also an abstract class rather than a functional interface, so it needs an anonymous
subclass, not a lambda — which is only worth knowing if you try the broken route first.

## 24. `net.minecraft.Util` does not exist under that name

There is no `net.minecraft.Util` to get `getMillis()` from. For a timed UI effect inside a screen, count ticks
down in `containerTick()` instead — the screen is already being ticked, and a tick count is the unit the rest of
a screen's state is in anyway.

## 25. `container` component counts are validated against each item's own max stack size

`ItemContainerContents` holds `ItemStackTemplate`, not `ItemStack`, and that record's codec only bounds `count`
to `ExtraCodecs.intRange(1, 99)` (`ItemStackTemplate.java:24`) — so reading the codec alone suggests any count
up to 99 is legal. It is not. `ItemStack.validateComponents` inspects `DataComponents.CONTAINER`,
`BUNDLE_CONTENTS` and `CHARGED_PROJECTILES` and runs `validateContainedItemSizes` over the contents, which
errors with

```
Item stack with count of 2 was larger than maximum: 1
```

for any entry whose count exceeds *that item's* `getMaxStackSize()` (`ItemStack.java:314`). One bad entry fails
the whole `/give`, not just the slot.

Two consequences worth remembering, both of which cost a test round:

- **A command that fails inside an `.mcfunction` prints nothing.** No chat error, no log line, and the
  surrounding commands keep running — `docs/dev/vstest/.../setup.mcfunction` printed both of its `say` lines
  and handed over seven of its eight chests with no indication that the eighth had failed. Pasting the same
  line into chat is what produced the message above.
- The check is on the *contained* item's own limit, so a `container` on a chest full of single-stack items
  (a Wireless Terminal, a Tuner, a Storage Manual, a shulker box) needs `count:1` on every one of them.

## 26. Sophisticated's upgrade slots are gated by an item tag, not by the upgrade API

**The finding, in one line from a real log:**

```
Upgrade slot gate 1: handler=...sophisticatedbackpacks.backpack.wrapper.BackpackWrapper$1
  resourceItem=vstorage:backpack_terminal_upgrade resourceItemIsUpgrade=true isValid(0)=false
```

`SophisticatedCore`'s `UpgradeHandler.isValid` is as permissive as it looks:

```java
// SophisticatedCore/upgrades/UpgradeHandler.java
public boolean isValid(int index, ItemResource resource) {
    return resource.isEmpty() || resource.getItem() instanceof IUpgradeItem<?>;
}
```

But **neither module uses it unwrapped.** Both `BackpackWrapper` (Backpacks) and `StorageWrapper` (Storage)
construct their `UpgradeHandler` as an anonymous subclass that ANDs a tag membership onto it:

```java
// SophisticatedBackpacks/backpack/wrapper/BackpackWrapper.java  (~line 320, anonymous subclass)
public boolean isValid(int index, ItemResource resource) {
    return super.isValid(index, resource) && (resource.isEmpty() || resource.is(ModItems.BACKPACK_UPGRADE_TAG));
}
// SophisticatedStorage/block/StorageWrapper.java (~line 134) is the same with STORAGE_UPGRADE_TAG.
```

The two tags are plain item tags in their own namespaces:

| Tag | Gate it opens |
| --- | --- |
| `sophisticatedbackpacks:upgrade` | every backpack's upgrade slots |
| `sophisticatedstorage:upgrade` | every Sophisticated storage block's upgrade slots |

**So an upgrade item from another mod must add itself to those tags**, whatever else it does. Ours does, in
`VSItemTags`, as optional entries in both so one installed module does not require the other.

**Why this is worth a section.** Every check reachable from the documented API says yes. `StorageUpgradeSlot
.mayPlace` calls `getResourceHandler().isValid(...)` *before* `canAddUpgradeTo`, so the item can implement
`IUpgradeItem`, return `Integer.MAX_VALUE` from its `IUpgradeCountLimitConfig`, declare no conflicts, and be
logged as `accepted` by `canAddUpgradeTo` on both sides — and the slot still refuses, silently, with no message
anywhere. That is three test rounds of §9.1 in one override. It is also the concrete case CLAUDE.md's "read the
source repository, not the jar" rule was written about: `javap` answers "what is the signature" and this is not a
signature question, it is a two-line override in a file there was no reason to open.

**How it was actually found:** by logging `isValid` and the handler's own class name from our side of the slot.
When a foreign gate refuses in silence, print *which object* refused — the class name was the whole answer.

**September 30 recheck, against the installed builds.** Core `26.2-1.4.102.2285` and Backpacks
`26.2-3.25.92.2105` accept the existing upgrade tags. The new `backpack_upgrade_slots` gametest constructs
Backpacks' actual `BackpackContainer`, then performs cursor insertion, removal and shift-click insertion through
its real menu. Both insertions preserve the hub link and create `BackpackTerminalContainer`. This verifies the
server path, not the client's mouse handling or tab rendering. Run it with
`gradlew runGameTestServer -PvstorageSophisticatedTests`; without Backpacks, the ordinary suite logs a skip.

The installed constructors, checked with `javap` after reading the 26.2 source, are
`BackpackContext.Item(String handlerName, int backpackSlotIndex)` and
`BackpackContainer(int windowId, Player player, BackpackContext context)`. The main inventory handler is
`"main"`. Reflection is confined to constructing the fixture, so Backpacks remains absent from the production
compile dependencies.

**A packet sink makes the foreign menu testable.** `makeMockServerPlayer` has no connection, and Sophisticated
sends settings packets while constructing its menu. `makeMockServerPlayerInLevel` logs in a player whose dummy
connection never negotiated Sophisticated's payloads, so it fails the mod channel check instead. A
`ServerGamePacketListenerImpl(MinecraftServer, Connection, ServerPlayer, CommonListenerCookie)` whose
`send(Packet<?>)` discards outbound packets supplies the missing fixture boundary without replacing slot logic.
These constructor and method signatures were verified against the cached 26.2 Minecraft sources.

The fresh dev-client probe then reported `isValid(0)=true` and `mayPlace=true`, and the user confirmed that
slotting works. The subsequent layout change stays on Core's tab API: actual position and `getTabRectangle`
move left, while `getTopY`/`getBottomY` retain the small native row for the right-side control's stacking and
coverage calculations. Its coverage predicate compares only Y, so the left tab ignores that predicate while
preserving the supplied open/close callbacks. `StorageScreenBase.getUpgradeSlotsRectangle()` supplies the
left rail boundary, including upgrade switches, which the panel must leave clear. These methods were checked
against the 26.2 source and the installed Core jar.

**A relocated child needs a root input listener.** The first left-side version drew correctly but none of its
buttons worked, including the collapsed icon. `StorageScreenBase.containerEventHandlerMouseClicked` calls the
screen's `getChildAt` first, and `WidgetBase.isMouseOver` accepts only the right-side parent control's rectangle.
The left tab is never reached. `ScreenEvent.Init.Post.addListener(GuiEventListener)` registers
`BackpackStripInput` directly on the screen; it exposes the same native tabs through their actual bounds and
uses `ContainerEventHandler` for nested focus, typing, scrolling, dragging and releases. It resolves tabs from
the current control on each dispatch because installing an upgrade rebuilds that control without another
screen init. This listener is installed on every init, independently of the diagnostic probe limit. API checked
against Core's 26.2 source, NeoForge's cached `ScreenEvent.java` and Minecraft's `ContainerEventHandler.java`.

## 27. NeoForge's config screen derives its labels from the *leaf* key, not the path

Round 4: "config item elements have no normal names just opackage names". They were the raw config keys, because
nothing supplied a translation for them. `ConfigurationScreen` builds one like this
(`ConfigurationSectionScreen#getTranslationKey`, NeoForge 26.2.0.66 sources):

```java
final String result = valueSpec != null ? valueSpec.getTranslationKey()
        : context.modSpec.getLevelTranslationKey(context.makeKeyList(key));
return result != null ? result : context.modId + ".configuration." + key;
```

So the keys a mod has to provide are:

| What | Key |
| --- | --- |
| a value's label | `<modid>.configuration.<leafKey>` |
| its tooltip | `<modid>.configuration.<leafKey>.tooltip` |
| a section's button | `<modid>.configuration.<leafKey>` and `…​.button` |
| the file's own button | `<modid>.configuration.section.<filename with every non-alphanumeric run replaced by "."​, lowercased>` |
| the file's screen title | the same, plus `.title` |

`vstorage-server.toml` therefore normalises to `vstorage.configuration.section.vstorage.server.toml` — the
`.toml` is part of it, which is easy to miss. Both file-level keys are passed the mod's display name as `%s`.

**The trap: it is the leaf key, so leaf names collide across sections.** `artisanBench.enabled` and
`salvageBench.enabled` both derive `vstorage.configuration.enabled`, and a value named `automation` collides with
a *section* of the same name. The fix is `ModConfigSpec.Builder#translation(String)` on the entries that clash,
which sets `ValueSpec.getTranslationKey()` and wins over the derivation. `VSConfig` does that for exactly those
three and lets the rest derive.

`TranslationChecker` collects every key it could not resolve and logs them together, so a missing label shows up
in the log rather than only on screen — worth reading after adding a config entry.

## 28. `RightClickItem` retains the exact hand that used the item

`PlayerInteractEvent.RightClickItem` takes `(Player, InteractionHand)` and inherits
`PlayerInteractEvent#getHand()` and `#getItemStack()`. The hand is not recoverable safely from the stack: a
player can hold two identical Config Cards, each with different data components. A client-only item screen must
therefore carry `event.getHand()` into its server request and the server must re-read that hand before changing
the stack. Verified with `javap` against NeoForge 26.2.0.63's universal jar.

## 29. There is no `render_type` in a 26.2 block model — the chunk layer comes from the sprite

Verified in the merged sources. `net/minecraft/client/resources/model/cuboid/FaceBakery.java` computes a
per-quad `Transparency` from the sprite *and the quad's UV region*:

```java
private static Transparency computeMaterialTransparency(Material.Baked material, CuboidFace.UVs uvs)
// ...
Transparency transparency = computeMaterialTransparency(material, uvs);
BakedQuad.MaterialInfo materialInfo = interner.materialInfo(
        BakedQuad.MaterialInfo.of(material, transparency, face.tintIndex(), shade, lightEmission, ...));
```

and `ChunkSectionLayer.byTransparency` turns that into the layer:

```java
if (transparency.hasTranslucent()) return TRANSLUCENT;
return transparency.hasTransparent() ? CUTOUT : SOLID;
```

So a 16×16 with fully transparent pixels lands on **cutout** with no declaration anywhere, and an opaque one lands
on **solid**. `Material` itself only carries `sprite` plus a `force_translucent` boolean; a grep of every `.java`
in the merged jar for `render_type` finds nine files and none of them is a model class.

Two things follow for §8.1's base coat plus overlay:

- **No `render_type` field is needed or accepted.** Do not add one; the overlay's own alpha is the declaration.
- **Coplanar quads still z-fight**, because solid and cutout are two passes over the same depth buffer. The
  overlay element is inflated by 0.03 of a texel (`vs_cube_faced.json`), which is invisible and enough. The first
  attempt used identical coordinates on the reasoning that "different layers cannot fight", and that reasoning is
  wrong.

## 30. Filtering baked quads: `BlockStateModelPart.getQuads(Direction)` is in world space

`BlockStateModelPart` is small enough to wrap:

```java
List<BakedQuad> getQuads(@Nullable Direction direction);
boolean useAmbientOcclusion();                    // deprecated by Neo
net.minecraft.util.TriState ambientOcclusion();   // Neo's replacement — TriState, not boolean
Material.Baked particleMaterial();
@BakedQuad.MaterialFlags int materialFlags();
```

Two facts that make §8.3's hidden faces possible without touching the blockstate:

- **The variant rotation is applied at bake time, cullfaces included.** A model whose overlay is on its north face,
  dispatched through `Y_ROT_90`, has that quad in the *east* bucket. So a face mask read off `getQuads(direction)`
  is in world space — the same space as the face the player clicked — and no rotation maths is needed anywhere.
- **A quad's sprite survives baking**: `quad.materialInfo().sprite().contents().name()` is the `Identifier` the
  model named. That is how `FaceOverlayPart` tells an overlay quad from a base-coat one — every overlay lives under
  `block/overlay/` and nothing else does. `materialInfo().tintIndex()` would also have worked (base coat 0, overlay
  −1) and was rejected as a discriminator that could quietly start matching the wrong quads if somebody changed a
  tint index for an unrelated reason.

Note `net.minecraft.util.TriState`: NeoForge's `TriState` is under the *Minecraft* package in 26.2, not
`net.neoforged.neoforge.common.util`.

## 31. A block with a position-dependent shape must say `hasDynamicShape()`

Verified in `BlockBehaviour.java`. `BlockStateBase.initCache()` builds a `Cache` **unless** the block says
otherwise, and the cache is computed against an *empty* world:

```java
if (!this.getBlock().hasDynamicShape()) {
    this.cache = new BlockBehaviour.BlockStateBase.Cache(this.asState());
}
// ...
this.collisionShape = block.getCollisionShape(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
```

and every later read goes through it:

```java
public VoxelShape getCollisionShape(BlockGetter level, BlockPos pos) {
    return this.cache != null ? this.cache.collisionShape : this.getCollisionShape(level, pos, CollisionContext.empty());
}
```

So overriding `getShape` to read the neighbours — which is what §4.16's cables do — is not enough on its own:
without `hasDynamicShape()` returning true, every cable in the world collides as whatever the shape happens to be
with no neighbours at all (for us, a bare six-pixel core with no arms), forever, and **nothing logs**. The visual
would be right and the collision would not, which is close to the hardest kind of report to interpret.

`isCollisionShapeFullBlock`, `isFaceSturdy` and `propagatesSkylightDown` come off the same cache, so the same flag
governs whether a slim block can be walked on, torches placed on it, and light let through.

## 32. Client-side per-position state that a *shape* reads cannot live in a client-only class

Not an API fact so much as a crash waiting to happen, found while wiring §4.16's cut mask.

`Block.getShape(state, BlockGetter, pos, ctx)` is called from both sides, and the `BlockGetter` is frequently
neither a `ServerLevel` nor a `ClientLevel` — a chunk snapshot handed to a collision or light pass has no level
behind it at all. So the fallback branch of "read the server's copy, else the client's mirror" is reachable on a
**dedicated server**, and if the mirror's class imports `net.minecraft.client.Minecraft` that branch is a
`NoClassDefFoundError` on the first collision check that arrives through one.

The split that works: the map lives in a common class with no client imports (`network/CableCutView`,
`network/PaintView`), and a client-only class owns the part that genuinely needs a client — applying the packet
and marking the chunk section dirty (`client/ClientCableCuts`, `client/ClientPaint`). On a server the common map
is simply always empty, which is the correct answer there because the server reads its saved copy instead.

## 33. Armour and offhand slots in somebody else's menu

For §7's equipment card on the terminal. All verified against the decompiled `InventoryMenu`, `ArmorSlot` and
`Inventory`.

- **`net.minecraft.world.inventory.ArmorSlot` is public**, and its constructor is
  `ArmorSlot(Container inventory, LivingEntity owner, EquipmentSlot slot, int slotIndex, int x, int y,
  @Nullable Identifier emptyIcon)`. It is the class that enforces `mayPlace` (`itemStack.canEquip(slot, owner)`),
  the max stack size of one, `canUseSlot`, the *Curse of Binding* check in `mayPickup`, and the `onEquipItem`
  call in `setByPlayer` that plays the equip sound. Re-implementing any of that is a copy that stops matching.
- **The container index for an equipment slot is `EquipmentSlot#getIndex(int base)`**, with `base` being
  `Inventory.INVENTORY_SIZE` (36). `InventoryMenu` writes the literal `39 - i` instead; `Inventory`'s own
  `EQUIPMENT_SLOT_MAPPING` is built from `getIndex(36)`, so that is the non-drifting spelling. Offhand is
  `Inventory.SLOT_OFFHAND` (40); body armour is 41 and saddle 42, which is why a hardcoded 36–40 range is a bug
  waiting for the next mob-equipment change.
- **The empty-slot sprites are public constants on `InventoryMenu`**: `EMPTY_ARMOR_SLOT_HELMET`,
  `…_CHESTPLATE`, `…_LEGGINGS`, `…_BOOTS`, `…_SHIELD` (`Identifier`, `container/slot/*`). A slot draws one by
  overriding `getNoItemIcon()`; `ArmorSlot` takes it as a constructor argument.
- **There is no `ArmorSlot` for the offhand.** `InventoryMenu` uses an anonymous `Slot` that overrides
  `setByPlayer` to call `owner.onEquipItem(EquipmentSlot.OFFHAND, …)` and `getNoItemIcon` to return the shield
  sprite. Copy that shape rather than looking for a class that does not exist.
- `Inventory#getContainerSize()` is `items.size() + EQUIPMENT_SLOT_MAPPING.size()`, so it already covers armour,
  offhand, body and saddle — a loop to `getContainerSize()` sees all of them.

## 34. Codec odds and ends confirmed while building the face screen

- **`ByteBufCodecs.idMapper(IntFunction<T> byId, ToIntFunction<T> toId)`** exists and returns
  `StreamCodec<ByteBuf, T>` — the shortest way to put an enum on the wire. There is a second overload taking an
  `IdMap<T>`.
- **`StreamCodec.composite` has a single-field overload** (`composite(codec1, getter1, constructor)`), so a
  one-field payload does not need a hand-written `StreamCodec`.
- **`GlobalPos.CODEC` and `GlobalPos.STREAM_CODEC`** are both public, the latter a
  `StreamCodec<ByteBuf, GlobalPos>` composed of `ResourceKey.streamCodec(Registries.DIMENSION)` and
  `BlockPos.STREAM_CODEC`. It is what to reach for when an item remembers a position: a bare `BlockPos` on an
  item is a cross-dimension bug waiting to be found (see §4.11's row 64).
- **A data attachment with no `serialize(...)` is transient**, which is the right shape for per-player state
  that must not reach the save file — `AttachmentType.builder(supplier).build()`.
- **`InputEvent.MouseScrollingEvent`** (NeoForge, game bus, client) carries `getScrollDeltaY()` and is
  cancellable with `setCanceled(true)`. Cancel it *only* when the gesture applied, or the player's hotbar scroll
  is stolen everywhere.

## 35. Building a `BakedQuad` by hand, for the joining base coat (§8.6)

All verified against the decompiled sources, not remembered. §8.6 needs to take a baked base-coat quad apart and
emit quarter-quads pointing at a different sprite, and every piece of that turned out to be reachable without
reflection or a mixin.

- **`BakedQuad` is a `record`**, in `net.minecraft.client.resources.model.geometry`, so it can simply be
  constructed:
  ```java
  new BakedQuad(pos0, pos1, pos2, pos3, uv0, uv1, uv2, uv3, direction, materialInfo, bakedNormals, bakedColors)
  ```
  Positions are `org.joml.Vector3fc` (use `Vector3f` to build one). There is a ten-argument convenience
  constructor that defaults `bakedNormals` to `BakedNormals.UNSPECIFIED` and `bakedColors` to
  `BakedColors.DEFAULT` — **prefer the twelve-argument one when copying an existing quad**, or a model that had
  baked normals loses them.
- **UVs are packed into a `long`, two floats per vertex.** The codec is
  `net.minecraft.client.model.geom.builders.UVPair` — an unrelated-looking class for what it does:
  ```java
  long packed = UVPair.pack(u, v);
  float u = UVPair.unpackU(packed);   // high 32 bits
  float v = UVPair.unpackV(packed);   // low 32 bits
  ```
  These are *atlas* coordinates, not 0–16 model coordinates and not sprite-local ones.
- **`TextureAtlasSprite` maps between the two.** `getU0()`/`getU1()`/`getV0()`/`getV1()` are the sprite's extent
  in the atlas; `getU(float offset)` and `getV(float offset)` take an offset **in 0..1** and return the atlas
  coordinate — the body is literally `u0 + (u1 - u0) * offset`. So moving a UV from one sprite to another of the
  same pixel size is:
  ```java
  float local = (atlasU - from.getU0()) / (from.getU1() - from.getU0());
  float moved = to.getU(local);
  ```
- **`BakedQuad.MaterialInfo` is a record too**, carrying `(sprite, layer, itemRenderType, tintIndex, shade,
  lightEmission, ambientOcclusion)`. Swapping the sprite means copying the rest across. The six-argument
  constructor is deprecated by NeoForge in favour of the seven-argument one.
- **Sprite lookup at render time is `AtlasManager`**, not `Minecraft#getTextureAtlas`:
  ```java
  Minecraft.getInstance().getAtlasManager().get(new SpriteId(atlasLocation, Identifier));
  ```
  `SpriteId` is a record `(atlasLocation, texture)` in `net.minecraft.client.resources.model.sprite`;
  `AtlasManager implements SpriteGetter`. **`TextureAtlas.LOCATION_BLOCKS` is `@Deprecated` in 26.2** with no
  named replacement in the class — take the atlas from a sprite you already have
  (`quad.materialInfo().sprite().atlasLocation()`) instead, which is more correct anyway.
- **`FaceBakery.defaultFaceUV(from, to, facing)`** is where a face's implicit 0–16 UVs come from, and
  `bakeQuad(...)` applies `modelState.inverseFaceTransformation(facing)` to them. That is the reason §8.6 derives
  a face's u and v axes from the quad's own geometry rather than from a table: **a blockstate rotation rotates the
  UVs**, so which world direction "right on the texture" means is not a property of the face.

### Stitching a sprite no model references

A sprite only reaches the atlas if something asks for it, and §8.6's four extra tiles are chosen at render time,
so no model file names them. The vanilla answer is an atlas definition, and mod definitions are merged with
vanilla's rather than replacing them — `assets/<namespace>/atlases/blocks.json`:

```json
{ "sources": [ { "type": "minecraft:directory", "source": "block/base", "prefix": "block/base/" } ] }
```

`DirectoryLister` is `record (String sourcePath, String idPrefix)` with the JSON field names **`source`** and
**`prefix`** (not `source_path`/`id_prefix`). It builds `FileToIdConverter("textures/" + source, ".png")`, so
`textures/block/base/interior.png` becomes the sprite `<namespace>:block/base/interior`. The registered source
types are in `SpriteSources.bootstrap()`: `single`, `directory`, `filter`, `unstitch`, `paletted_permutations`,
plus whatever NeoForge's `RegisterSpriteSourcesEvent` adds.

## 36. Enchantment levels are not clamped to `max_level` — only *generation* respects it

Verified from `net/minecraft/world/item/enchantment/{Enchantment,ItemEnchantments,LevelBasedValue}.java` in
the 26.2 sources jar, while designing Aetherial Enchanting's over-cap levels. This is the fact the whole
"extended enchantment levels" idea rests on, and it is the opposite of what is usually assumed.

`Enchantment` is a record, fully data-driven, registered in `Registries.ENCHANTMENT`:

```java
public record Enchantment(Component description, Enchantment.EnchantmentDefinition definition,
                          HolderSet<Enchantment> exclusiveSet, DataComponentMap effects) {
    public static final int MAX_LEVEL = 255;
}

public record EnchantmentDefinition(HolderSet<Item> supportedItems, Optional<HolderSet<Item>> primaryItems,
                                    int weight, int maxLevel, Cost minCost, Cost maxCost, int anvilCost,
                                    List<EquipmentSlotGroup> slots) { }
```

`max_level` is codec-constrained to `ExtraCodecs.intRange(1, 255)`, and `weight` to `intRange(1, 1024)`.

**The storage layer does not enforce `max_level`.** `ItemEnchantments.Mutable` clamps to 255 and nothing else:

```java
this.enchantments.put(enchantment, Math.min(level, 255));                    // set
this.enchantments.merge(enchantment, Math.min(level, 255), Integer::max);    // upgrade
```

So a Sharpness VIII written onto a stack stores, serialises and survives a reload perfectly well. `max_level`
governs the *generation* paths — the enchanting table, loot providers, anvil combining — not what a level may
legally be. A mod that writes the component itself is not a generation path, so **it does not need to override
the vanilla enchantment entry's `max_level` at all.** That kills the "datapack override vs parallel entry"
dilemma: the third option, *neither*, is the correct one, and it is the only one that does not fight other
enchantment mods over the same file.

**Effects keep scaling on their own.** Every vanilla effect value is a `LevelBasedValue`, an unbounded
`float calculate(int level)` — `Linear(base, perLevelAboveFirst)`, `LevelsSquared(added)`, `Exponent`,
`Fraction`, `Clamped(value, min, max)`, and `Lookup(List<Float> values, LevelBasedValue fallback)` which falls
through to its fallback past the end of the table:

```java
return level <= this.values.size() ? this.values.get(level - 1) : this.fallback.calculate(level);
```

So an over-cap level gets a sensible value from vanilla's own formula with no datapack work — *unless* the
enchantment uses a bare `Lookup` whose fallback is a constant, which silently flatlines. Check the effect of
each enchantment before promising it scales.

**Two things that do still bite.**

`Enchantment.getFullname(Holder<Enchantment>, int level)` is **static**, and hardcodes its colour — red for
anything in `EnchantmentTags.CURSE`, gray otherwise:

```java
public static Component getFullname(Holder<Enchantment> enchantment, int level) {
    MutableComponent result = enchantment.value().description.copy();
    result = ComponentUtils.mergeStyles(result, Style.EMPTY.withColor(
        enchantment.is(EnchantmentTags.CURSE) ? ChatFormatting.RED : ChatFormatting.GRAY));
    if (level != 1 || enchantment.value().getMaxLevel() != 1) {
        result.append(CommonComponents.SPACE).append(Component.translatable("enchantment.level." + level));
    }
    return result;
}
```

`ItemEnchantments.addToTooltip` calls it directly at both of its call sites and there is no NeoForge hook in
between, so **recolouring an enchantment line means a Mixin on `getFullname`** — one method, both call sites.
Rewriting the component from a tooltip event afterwards means string-matching a translated name, which breaks
in every locale.

The level numeral is `Component.translatable("enchantment.level." + level)`. Vanilla ships those keys only
through **`enchantment.level.10`**; past that the tooltip renders the raw key. A mod allowing level 11+ must
ship its own lang entries.

---

## 37. Which vanilla enchantments actually keep scaling past the cap — the census §36 asked for

§36 ends by saying "check the effect of each enchantment before promising it scales", and warns specifically
about `LevelBasedValue.Lookup` with a constant fallback. That check has now been run against every candidate in
Aetherial Enchanting's first set, from `data/minecraft/enchantment/*.json` in the 26.2 client jar and the
sources behind it. **The warning was aimed at the wrong failure mode.**

**No vanilla enchantment flatlines through `Lookup`.** `minecraft:lookup` appears exactly once in all of 26.2 —
in `wind_burst.json` — and its fallback is `minecraft:linear`, so even that one keeps scaling. Zero candidates
use it.

### The form that actually bites: a bare float is a `Constant`

```java
Codec<LevelBasedValue> CODEC = Codec.either(LevelBasedValue.Constant.CODEC, DISPATCH_CODEC)...
record Constant(float value) implements LevelBasedValue {
    public static final Codec<Constant> CODEC = Codec.FLOAT.xmap(Constant::new, Constant::value);
    public float calculate(int level) { return this.value; }   // every level, same number
}
```

A plain number where the JSON wants a `LevelBasedValue` is legal, is a `Constant`, and returns the same value
forever. It is far commoner in vanilla than `Lookup`, it is invisible when skimming a file — the field just
looks like a number — and it is what genuinely kills two candidates.

### Three flatline modes, not one

| Mode | How it looks | Who it hits |
| --- | --- | --- |
| Bare-float `Constant` | `"max_damage": 5.0` | Thorns (fatally), Bane of Arthropods (partly) |
| A clamp in game code, not in the JSON | the JSON scales fine and something downstream caps it | Protection (fatally), Efficiency (at 32) |
| No `effects` block at all | behaviour lives in loot tables | Fortune, Looting — both fine, but check elsewhere |

### The census

| Enchantment | Value form | Verdict |
| --- | --- | --- |
| Sharpness, Smite, Fire Aspect, Knockback, Power, Punch | `linear` | scales forever, nothing to watch |
| Bane of Arthropods | `linear` damage; slowness `min/max_amplifier` constant `3.0` | damage scales, the slowness tier never does |
| **Thorns** | chance `linear` 0.15/level; `min_damage` **1.0**, `max_damage` **5.0** constant | **dead from VII** — see below |
| **Protection** | `linear` base 1 / +1 per level | **dead at a full Protection V set** — see below |
| Unbreaking | `fraction` of two `linear`s | asymptotes, never flatlines — see below |
| Efficiency | `levels_squared` added 1.0 | flatlines at **level 32** |
| Fortune | **no `effects` block whatsoever** | scales, via loot tables |
| Looting | only `equipment_drops` in the JSON | scales, via loot tables |

**Thorns.** `DamageEntity` takes `LevelBasedValue minDamage, maxDamage`, and `thorns.json` supplies bare floats
for both — so the damage is 1–5 at every level. Only the *chance* is a `LevelBasedValue.Linear` at 0.15 per
level, which reaches 1.0 at **level 7**. From VII upward Thorns has no scaling of any kind left: the chance is
saturated and the damage was never level-dependent to begin with. Extending it does literally nothing.

**Protection.** The per-piece value is the level, but `getDamageProtection` sums across all equipment unclamped
and hands the total to:

```java
public static float getDamageAfterMagicAbsorb(float damage, float totalMagicArmor) {
    float realArmor = Mth.clamp(totalMagicArmor, 0.0F, 20.0F);   // CombatRules.MAX_ARMOR
    return damage * (1.0F - realArmor / 25.0F);
}
```

Four pieces of Protection V is 20, which is exactly `MAX_ARMOR`. **A vanilla-legal full set already saturates
the cap**, so every over-cap Protection level is worth nothing on a full set. It is only ever visible on a
partial set or mixed with the other protection enchantments, which share the same pool.

**Unbreaking.** `remove_binomial` over a `fraction` of two linears, so it approaches a ceiling rather than
hitting one. Non-armour is `L / (L+1)` → 100%; **armour is `2L / (5L+5)` → 40%**, and it is already 30% at
level III. Extending armour Unbreaking buys about ten percentage points, ever. Not a bug, but not a reward.

**Efficiency.** `level² + 1`, applied to the `mining_efficiency` attribute, which is
`new RangedAttribute("attribute.name.mining_efficiency", 0.0, 0.0, 1024.0)`. So it flatlines at level 32. A real
ceiling, far past any sane one.

**Fortune and Looting do their work in loot tables, not in the enchantment.** `fortune.json` has no `effects`
key at all — it is a pure marker read by `ApplyBonusCount`, whose three formulas (`ore_drops`,
`uniform_bonus_count`, `binomial_with_bonus_count`) are all unbounded in level. Looting's JSON carries only the
`equipment_drops` chance; the drop-count bonus is `EnchantedCountIncreaseFunction`:

```java
float addition = level * this.count.getFloat(context);
itemStack.grow(Math.round(addition));
if (this.hasLimit()) itemStack.limitSize(this.limit);   // limit defaults to 0 = no limit
```

Unbounded unless a given loot entry sets `limit`. That is per loot table and belongs to whoever wrote it, so a
mod extending Looting does not control it.

**The rule to carry forward:** "does it use `Lookup`" is not the check. The check is *does the number in the
JSON depend on level at all*, and then *does anything downstream clamp it*. The second half cannot be answered
from the enchantment file — it needs the effect's consumer.

---

## 38. A mod's own datapack registry, verified while building Aetherial Enchanting's per-enchantment ceilings

For data that is *design data* rather than a model or a recipe — a table of numbers a pack maker should be able
to retune without touching code — a datapack registry is the right shape, and it is a single event listener.

```java
// net/neoforged/neoforge/registries/DataPackRegistryEvent.java, fired on the MOD bus, on BOTH logical sides
public <T> void dataPackRegistry(ResourceKey<Registry<T>> registryKey, Codec<T> codec, @Nullable Codec<T> networkCodec);
```

```java
public static final ResourceKey<Registry<EnchantmentCeiling>> ENCHANTMENT_CEILING =
    ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(MOD_ID, "enchantment_ceiling"));

modBus.addListener((DataPackRegistryEvent.NewRegistry event) ->
    event.dataPackRegistry(ENCHANTMENT_CEILING, EnchantmentCeiling.CODEC, EnchantmentCeiling.CODEC));
```

**The JSON path is not where you would guess.** Entries load from
`data/<datapack_namespace>/<registry key namespace>/<registry name>/<path>.json` — the registry key's *own*
namespace is a path segment, not the pack's. For key `aetherial:enchantment_ceiling`, an entry with id
`minecraft:sharpness` lives at `data/minecraft/aetherial/enchantment_ceiling/sharpness.json`. So a mod extending
another mod's entry writes under *that* mod's namespace, which is what makes cross-mod extension need no
coordination.

**`networkCodec` is the sync switch, and it is also a compatibility promise.** Pass it and the registry is synced
to clients and readable through `ClientPacketListener#registryAccess()`; pass `null` and it is not, and clients
without the mod may still join. It takes a plain `Codec<T>`, not a `StreamCodec`, so the same codec serves both.

**Reading one back, and the two accessor names 26.2 changed:**

```java
RegistryAccess access = level.registryAccess();
Optional<Registry<T>> registry = access.lookup(KEY);          // lookupOrThrow(KEY) for the throwing form
Optional<T> entry = registry.flatMap(r -> r.getOptional(id)); // getValue(id) is the @Nullable form
```

`RegistryAccess#registryOrThrow` from the 1.21 era is **`lookupOrThrow`** here, and `ResourceKey#location()` is
`identifier()` (§19).

**Keying entries by the id of the thing they describe is worth doing deliberately.** The obvious alternative —
a flat list of records each naming its subject in a field — makes every lookup a scan of the registry and lets
two entries disagree about one subject with no defined winner. Keying by id makes a second opinion
unrepresentable and every lookup a map hit. The cost is that the file's subject is its filename.

**Do not cache the contents in a static.** Datapack registries are rebuilt on `/reload`, and in a singleplayer
JVM the client's copy and the server's are different instances — a static map is two correctness bugs whose
symptoms nobody will connect back to it. With id-keyed entries there is nothing left worth caching anyway.

---

## 39. `supported_items` is a generation gate too, and `slots` guards less than it looks like it does

The sibling of §36, found when Aetherial Enchanting needed the altar to put Protection on an elytra. The same
answer holds for a second field, and the consequence is larger: **which items an enchantment may sit on is not
enforced anywhere on the effect path.**

Effects are dispatched by `EnchantmentHelper.runIterationOnItem(ItemStack, EquipmentSlot, LivingEntity, …)`,
and the entire gate is this:

```java
for (Entry<Holder<Enchantment>> entry : itemEnchantments.entrySet()) {
    Holder<Enchantment> enchantment = entry.getKey();
    if (enchantment.value().matchingSlot(slot)) {          // <- the only check
        method.accept(enchantment, entry.getIntValue(), itemInUse);
    }
}
```

```java
public boolean matchingSlot(EquipmentSlot slot) {
    return this.definition.slots().stream().anyMatch(group -> group.test(slot));
}
```

`supported_items` is never consulted. It reaches gameplay only through NeoForge's
`IItemExtension#supportsEnchantment`, which defaults to `stack.is(Items.ENCHANTED_BOOK) || enchantment.value().isSupportedItem(stack)`
and is called by the enchanting table and the anvil — the generation paths again. **A mod that writes the
enchantment component directly is not a generation path**, so it may put any enchantment on any item and
vanilla will honour it.

**`slots` is a different matter, but it guards less than it looks like it does.** There are two dispatch
families, and only one of them checks it:

| Dispatch | Slot check? | What goes through it |
| --- | --- | --- |
| `runIterationOnItem(stack, visitor)` — 2-arg | **no** | effects of the item *in use*: `modifyDamage`, `modifyKnockback`, durability, block XP, ammo, projectile count/spread/piercing, attributes, fishing, crossbow charge, trident spin, repair-from-XP |
| `runIterationOnEquipment(owner, visitor)` | **yes**, per slot | effects of what is *worn or held in a slot*: `getDamageProtection`, damage immunity, mob XP, post-attack effects, location-changed, ticking, equipment drop chance |

So the rule is not "slots gates everything". It is:

- An enchantment whose effect fires **because you are wearing the item** is gated by `slots`.
- An enchantment whose effect fires **because you are using the item** is dispatched straight off that stack
  with no slot check at all, and applies from wherever the stack happens to be in use.

Sharpness on a helmet is the instructive case. `modifyDamage` takes the 2-arg path, so the enchantment **does**
apply — if the player swings the helmet. It contributes nothing while the helmet is worn, because nothing on
the wearing path consults it. It is not inert; it is inert *in the way anyone would actually use a helmet*.

That distinction matters for anything offering arbitrary pairings: there is no mechanical predicate that
separates a sensible pairing from a silly one, because the game will honour most of them somewhere. Whether a
pairing is worth selling is a design judgement, not a `matchingSlot` call.

**Worked example — Protection on an elytra, which does work:**

- `protection.json` has `"slots": ["armor"]`, and its effect is `damage_protection`, which is on the
  equipment path — so `slots` genuinely is the gate here.
- `EquipmentSlotGroup.ARMOR` is `slot -> slot.isArmor()`, and `EquipmentSlot#isArmor()` is
  `type == HUMANOID_ARMOR || type == ANIMAL_ARMOR`.
- An elytra occupies `EquipmentSlot.CHEST`, whose type is `HUMANOID_ARMOR`.

So `matchingSlot(CHEST)` is true and the damage reduction applies, even though the elytra is not in
`#minecraft:enchantable/armor`. The only thing that stopped it was the anvil.

**The pair of rules to carry, for both this and §36:** the enchantment JSON's `max_level` and `supported_items`
describe *how vanilla hands the enchantment out*. `slots`, and the effect values themselves, describe *what it
does once it is there*. A mod writing the component skips the first pair entirely and is bound by the second.

---

## 40. `exclusive_set` is the third generation gate — and that completes the pattern

Found when Aetherial Enchanting needed the altar to put Infinity and Mending on one bow. Same answer as §36
and §39, and with this one the shape is worth stating as a rule rather than as three separate discoveries.

`Enchantment.areCompatible` is the check:

```java
public static boolean areCompatible(Holder<Enchantment> enchantment, Holder<Enchantment> other) {
    return !enchantment.equals(other)
        && !enchantment.value().exclusiveSet.contains(other)
        && !other.value().exclusiveSet.contains(enchantment);   // symmetric — either side can declare it
}
```

It is called from **exactly three places**, and all three are generation:

| Caller | What it serves |
| --- | --- |
| `AnvilMenu` | combining in an anvil |
| `EnchantmentHelper#filterCompatibleEnchantments` | the enchanting table's random roll |
| `EnchantmentHelper#isEnchantmentCompatible` | the loot / enchant-randomly paths |

Nothing on the effect path asks. **An item carrying both Infinity and Mending simply has both, and both work.**

### The rule the three sections add up to

| Field | Gates | Enforced at runtime? | § |
| --- | --- | --- | --- |
| `max_level` | how high generation will roll | **no** — storage clamps to 255 and nothing else | 36 |
| `supported_items` | which items generation and the anvil will accept | **no** — only NeoForge's `supportsEnchantment`, which they call | 39 |
| `exclusive_set` | which enchantments generation will combine | **no** — only the three callers above | 40 |
| `slots` | — | **yes**, but only for effects dispatched per equipment slot | 39 |
| the effect values | — | **yes**, always — they are the behaviour | 37 |

**Everything in the enchantment definition that sounds like a restriction describes how vanilla hands the
enchantment out. A mod that writes the enchantment component is not handing it out, so none of it binds.** What
binds is `slots` — and only for the worn-item half of the effects — and the effect values themselves, which is
why §37's census matters and these three do not.

Practically: a mod may put any enchantment on any item at any level in any combination, and vanilla will run it.
The restraint has to come from the mod's own design, because the game will not supply it.

### The one that is worth refusing anyway

`exclusive_set/mining` is Fortune and Silk Touch, and pardoning that pair is legal and pointless: vanilla's
block loot tables branch on a Silk Touch `match_tool` condition first, so when both are present the Silk Touch
branch is taken and the `apply_bonus` Fortune branch is never reached. The enchantment sits on the tool, reads
correctly on the tooltip, and does nothing. It is the §39 "Sharpness on a helmet" failure wearing a different
hat — worth checking for on any pair before offering it, because *legal* and *functional* are different
questions everywhere in this system.

## 41. A second bar in the item slot, and the exact rows vanilla leaves free

Verified while building Aetherial Enchanting's integrity bar, but the geometry is vanilla's, so it holds for any
mod drawing a second bar (energy, charge, fullness).

**The API is per-item, and there is no wildcard.**

```java
// net.neoforged.neoforge.client.IItemDecorator
boolean render(GuiGraphicsExtractor guiGraphics, Font font, ItemStack stack, int xOffset, int yOffset);
// registered on the MOD bus, client only:
// net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent#register(ItemLike, IItemDecorator)
```

`ItemDecoratorHandler.of(stack)` is `DECORATOR_LOOKUP.getOrDefault(stack.getItem(), EMPTY)` — a plain
`ImmutableMap<Item, …>` keyed by item, built once from the event. So a decorator that has to apply to *any*
item is registered by iterating `BuiltInRegistries.ITEM`; that is not a workaround, it is the only shape the API
offers. The event fires after registries freeze, so modded items are present and get it too. The return value
means "I changed the render state, reset it for the next decorator" — two `fill` calls do not, so return false.

**The rows.** From `GuiGraphicsExtractor#itemBar`, which is what the decorator draws after:

```java
int left = x + 2;
int top  = y + 13;
this.fill(RenderPipelines.GUI, left, top, left + 13, top + 2, -16777216);              // backdrop, rows 13-14
this.fill(RenderPipelines.GUI, left, top, left + itemStack.getBarWidth(), top + 1, …); // bar,      row  13
```

The durability bar is 13 px wide at `x + 2`, and occupies **rows `y+13` and `y+14`** of the 16×16 cell. That
leaves **exactly one row, `y+15`**, before the cell ends. A second bar that copies vanilla's two-row
bar-plus-shadow therefore hangs one row outside the cell, onto the slot border — which is a different colour in
every screen that draws a slot. One row, with the backdrop and the fill sharing it, is the only shape that stays
inside the cell.

**Row `y+14` is only a shadow, and a second bar should take it rather than the free row below.** Read the two
fills again: the backdrop covers rows 13 and 14, and the coloured row is drawn over row 13 alone. Nothing
informative is ever in row 14 — it is 13 px of black at the same left inset, which is exactly the footprint of
a second bar. Overdrawing it costs nothing and makes the two bars touch, which is what makes them read as a
pair; a bar parked at `y+15` instead reads as a stray line near the bottom edge of the cell. Tested in a client
both ways, at Aetherial Enchanting's request.

Order within `itemDecorations`: `itemBar`, `itemCooldown`, `itemCount`, then the mod decorators — so a decorator
draws over the cooldown shade and under nothing.

`ItemStack#getBarWidth` rounds a nearly-empty bar down to zero. Worth not copying: whether "almost none" should
look like "none" is a question about the thing being measured, and for anything with a penalty at zero the
answer is no.

---

## 42. Setting up a Mixin at 26.2, and the `compatibilityLevel` trap that fails *silently*

Verified in Aetherial Enchanting, on the tint of `Enchantment.getFullname` (§36), but none of it is that mod's:
this is what it takes for any mod in this workspace to add its first Mixin.

**No annotation processor, no refmap, no build.gradle change.** ModDevGradle 2.0.144 already puts the Mixin
API on the compile classpath, and 26.2 runs on official mappings, so there is nothing to generate. Three files
and one block:

```json
// src/main/resources/<mod_id>.mixins.json
{
  "required": true,
  "minVersion": "0.8",
  "package": "<mod package>.mixin",
  "compatibilityLevel": "JAVA_25",
  "mixins": ["SomeMixin"],
  "client": [],
  "server": [],
  "injectors": { "defaultRequire": 1 }
}
```

```toml
# src/main/templates/META-INF/neoforge.mods.toml -- shape confirmed against Sodium, Jade and Balm at 26.2
[[mixins]]
    config="${mod_id}.mixins.json"
```

`defaultRequire: 1` is worth keeping: it turns a mixin that matched nothing into a boot crash rather than a
feature that quietly does not happen.

### The trap: `compatibilityLevel` must be **at or above** the target's class version, never below

**Minecraft's own classes at 26.2 are class file version 69 (Java 25).** Mixin refuses to apply a mixin whose
declared compatibility level supports a *lower* class version than the target — and it refuses **per mixin, at
DEBUG level, without failing the boot.** The mod loads, nothing crashes, and the mixin simply never runs.

Balm ships this bug in the 26.2 jar in the shared mods folder, which is how it was found:

```
balm.mixins.json:BlockStateBaseAccessor from mod balm: Class version 69 required is higher than
the class version supported by the current version of Mixin (JAVA_17 supports class version 61)
```

The reflex when the runtime then says this about your own config is to lower the number. **Do not** — that is
the failure above:

```
Compatibility level JAVA_25 specified by aetherial.mixins.json is higher than the maximum level
supported by this version of mixin (JAVA_13).
```

That line is **DEBUG and harmless**: the level is capped and the mixin applies normally. Declaring too high
costs a log line; declaring too low costs the mixin. So declare `JAVA_25` and ignore the notice.

(The `JAVA_13` in that message is the ceiling of the Mixin build NeoForge 26.2.0.63 actually ships, which is
older than the `sponge-mixin` 0.17.3 in the Gradle cache — that one has `JAVA_25` in its `CompatibilityLevel`
enum. Checking the cached jar's enum is therefore *not* evidence about the runtime; the run log is.)

### Confirm it applied, because "the server booted" does not

A successful application is a DEBUG line naming the mixin and the target:

```
Mixing EnchantmentFullnameMixin from aetherial.mixins.json into net.minecraft.world.item.enchantment.Enchantment
```

`gradlew runGameTestServer` is enough to produce it and needs no client and no EULA. Two things to know before
reading the output: the `MixinFacade` lines at INFO list only the configs that were *rejected*, so absence
there proves nothing; and `run/logs/latest.log` is **not** that run's log, so grep the console output instead.

### One more, from the same mixin

**A client-looking method is not always client-only.** `Enchantment.getFullname` is called by
`EnchantCommand` as well as by `ItemEnchantments.addToTooltip`, so it belongs in the config's `mixins` array
rather than `client`, and nothing it touches may be a client-only class. `net.minecraft.tags.EnchantmentTags`
is where `CURSE` lives at 26.2 — the `tags` package, not the enchantment one.
---

## 43. An atlas definition file is read from the *atlas's* namespace, not from yours

The block atlas is `AtlasIds.BLOCKS`, which is `Identifier.withDefaultNamespace("blocks")` — namespace
`minecraft`. `SpriteSourceList.load` turns that id into the file it reads:

```java
// net.minecraft.client.renderer.texture.atlas.SpriteSourceList
private static final FileToIdConverter ATLAS_INFO_CONVERTER = new FileToIdConverter("atlases", ".json");

public static SpriteSourceList load(ResourceManager resourceManager, Identifier atlasId) {
    Identifier resourceId = ATLAS_INFO_CONVERTER.idToFile(atlasId);   // minecraft:atlases/blocks.json
    for (Resource entry : resourceManager.getResourceStack(resourceId)) { ... }
}
```

and `idToFile` is `id.withPath(prefix + "/" + id.getPath() + extension)` — **`withPath` keeps the namespace.**
So the only file the block atlas ever reads is `assets/minecraft/atlases/blocks.json`.

**A mod that wants its sprites in a vanilla atlas ships `assets/minecraft/atlases/blocks.json`, not
`assets/<mod_id>/atlases/blocks.json`.** The latter is not an error and produces no warning; it is simply never
opened. This is not a namespace collision: `getResourceStack` returns that path from *every* pack, mod jars
included, and the loop does `loaders.addAll` over all of them, so every mod's sources are concatenated.

Confirmed against the 26.2 jars in `mods/`: Sophisticated Backpacks ships `assets/minecraft/atlases/blocks.json`
and Sophisticated Storage ships `blocks.json`, `chests.json` and `shulker_boxes.json` under `assets/minecraft/`.
JEI's `assets/jei/atlases/gui.json` looks like a counter-example and is the rule restated — JEI registers an
atlas of *its own*, whose id is `jei:gui`, so `idToFile` resolves into `jei`.

**The sprites themselves stay in your namespace.** `DirectoryLister` builds
`new FileToIdConverter("textures/" + source, ".png")` and calls `listMatchingResources`, which scans **all**
namespaces, then re-prefixes what it finds:

```json
{ "sources": [ { "type": "minecraft:directory", "source": "block/base", "prefix": "block/base/" } ] }
```

picks up `vstorage:textures/block/base/interior.png` and stitches it as `vstorage:block/base/interior`. Only the
definition file moves; the PNGs do not.

**Why this costs a round rather than a minute.** Nothing logs. The sprite is simply absent from the atlas, and
`SpriteSourceList.list` puts `MissingTextureAtlasSprite.create()` in at index 0, so a later
`AtlasManager.get(new SpriteId(atlas, id))` hands back the missing-texture sprite instead of failing. Every
model reference resolves, every file is present on disk, and the block renders black-and-magenta — which reads
as "the texture is missing" and sends you looking for a missing texture that is right there.

This is what `block/base/{interior,column,row,corner}` did (§8.6's joining base coat). Those four are reached
only from hand-built quads in `ConnectedBasePart` and are named by no model JSON, so the atlas file is the
*only* thing that puts them on the atlas — which makes this class of block the one where the mistake is
invisible until it renders.

---

## 44. A face with no `uv` derives it from the element box — so an oversized element fails to *bake*

An element drawn slightly larger than the block, to lift an overlay off the face under it:

```json
{ "from": [-0.03, -0.03, -0.03], "to": [16.03, 16.03, 16.03],
  "faces": { "north": { "texture": "#overlay", "cullface": "north" } } }
```

**A face that omits `uv` gets one derived from the element's own coordinates.** For this box that derivation is
`[-0.03, -0.03, 16.03, 16.03]`, which is expanded outward to whole texels and handed to
`NativeImage.getTransparency(x0, y0, x1, y1)` while the sprite's transparency is computed. That method
bounds-checks and throws:

```
java.lang.IllegalArgumentException: Cannot compute translucency out of bounds: [-1, -1, 17, 17] in 16x16 image
```

which `ModelBakery` catches and reports per blockstate:

```
[resourceLoad/WARN] [minecraft/ModelBakery]: Unable to bake model:
  'Block{vstorage:export_node}[color=lime,facing=south]': java.lang.IllegalArgumentException: ...
```

**The model is then dropped and the block renders as missing texture.** This is the loudest of the
missing-texture causes and still the easiest to misread, because the words say *translucency* and *image* while
the mistake is in the element's geometry, and because the file it names has nothing wrong with its textures.

**The fix is one explicit `"uv": [0, 0, 16, 16]` per oversized face**, not a smaller box — shrinking the element
back inside the block is what the 0.03 was there to avoid (z-fighting between the overlay and the base coat).
Vanilla's own oversized elements always carry explicit UVs for this reason.

**It is per blockstate, not per model**, so the count is multiplied by every variant: here two templates with
seven overlay faces between them produced 667 warnings across 13 blocks, which is worth knowing before reading
the log as 667 separate problems.

⚠ **`./gradlew build` does not catch this.** Baking happens in a client, and datagen only writes the JSON. The
only way to see it is `runClient` and a grep for `Unable to bake model`. Worth doing after any change to a model
template, because the symptom in-game — a purple-and-black block — looks exactly like a missing PNG.

### The neighbouring trap: Blockbench exports are not vanilla models

Two things in a Blockbench export do not survive the trip, both silent:

- **`"rotation": {"x": 0, "y": 0, "z": 90, "origin": [...]}`** is Blockbench's free-form rotation. A vanilla
  block model takes `{"angle": <one of -45, -22.5, 0, 22.5, 45>, "axis": "x"|"y"|"z", "origin": [...]}` — one
  axis, five angles. A 90 degree turn cannot be written at all, and has to be folded into `from`/`to`, which
  works precisely because a right-angle turn maps an axis-aligned box to an axis-aligned box.
- **`"texture_size": [32, 32]`** rescales the UVs Blockbench writes. Vanilla ignores the field and reads the
  UVs as 16x16, so every UV is out by the ratio — and an export can also emit *negative* UVs, which lands back
  on the bake failure above.

## 45. Decorative slab and stair registration and datagen in 26.2

Checked against `mergeWithSources_*_output.jar` before adding Base Coat building forms. `StairBlock` takes
`(BlockState baseState, BlockBehaviour.Properties properties)`; `SlabBlock` takes only
`(BlockBehaviour.Properties properties)`. The model generators expose
`BlockModelGenerators.createStairs(Block, MultiVariant inner, MultiVariant straight, MultiVariant outer)`
and `createSlab(Block, MultiVariant bottom, MultiVariant top, MultiVariant full)`. Their model templates are
`ModelTemplates.STAIRS_INNER`, `STAIRS_STRAIGHT`, `STAIRS_OUTER`, `SLAB_BOTTOM`, and `SLAB_TOP`.
`BlockLootSubProvider.createSlabItemTable(Block)` handles double slabs dropping two items.

## 46. Native modded workstation screens inside the Tool Link composite

Checked against local Minecraft 26.2 and NeoForge 26.2.0.63 source jars. `ServerPlayer.openMenu(MenuProvider)`
returns `OptionalInt` containing the new container id; each native or modded workstation retains its own menu.
`AbstractContainerScreen#getMenu`, `getLeftPos`, `getTopPos`, `getImageWidth`, and `getImageHeight` are public,
so a side pane can measure unused screen margin without moving station slots. Current screen is
`Minecraft.getInstance().gui.screen()` in 26.2, not `Minecraft.screen`.

NeoForge `ScreenEvent.Render.Post`, `ScreenEvent.MouseButtonPressed.Pre`, and
`ScreenEvent.MouseScrolled.Pre` expose the native screen and GUI coordinates. Input `Pre` events are cancellable,
so pane clicks can be consumed before a modded screen receives them. `ScreenEvent.Opening` exposes old and new
screens; its transition clears a previous pane session. `GuiGraphicsExtractor#itemDecorations` accepts an
explicit count string for compact network totals.

`ScreenEvent.Render.Pre` runs before native screen render. Many screens place background textures from
`(height - imageHeight) / 2`, so changing `topPos` alone misaligns textures and slots. `Screen#resize` updates
layout height and rebuilds widgets, moving native station controls into the former crafting section. The physical
height still comes from `Window#getGuiScaledHeight` when computing the page's layout. Vanilla `Slot#container`
and `Slot#getContainerSlot` identify player inventory slots. `ScreenEvent.MouseButtonPressed.Pre`,
`MouseDragged.Pre`, and `MouseButtonReleased.Pre` can cancel physical events at their re-drawn positions;
passing a `MouseButtonEvent` with native slot coordinates to the native screen preserves its drag and click
rules without replacing the station menu.
`Gui#setScreen` calls `MouseHandler#releaseMouse`, whose cursor reset runs only when mouse was grabbed; page
switches still save and restore GLFW cursor coordinates to avoid a visible jump.
`AbstractContainerMenu#broadcastChanges` calls `synchronizeCarriedToRemote`, so setting the carried stack
on the server after a pane withdrawal sends the new cursor stack to the client.
`ServerPlayer#openMenu` closes the previous menu first; `AbstractContainerMenu#removed` otherwise returns its
carried stack to inventory. Clear the old cursor before a page switch, then set it on the new menu after open.

## 47. Vanilla workstation pages delegated inside TerminalMenu

Checked against local Minecraft 26.2 source jar. `MenuProvider#createMenu` builds the linked block's real
`AbstractContainerMenu` without calling `ServerPlayer#openMenu`; TerminalMenu remains the player's active menu.
`AbstractContainerMenu#clicked` and `clickMenuButton` are public, so the terminal can delegate station input and
inventory clicks. `ContainerSynchronizer` can send initial slot/data state and later deltas through custom
payloads. `MenuType#create` builds the matching client menu. `MenuScreens#getScreenFactory` exposes a screen
constructor; calling its `create` directly makes a native screen without changing the active screen.

`Screen#init` and `extractBackground` are public. `AbstractContainerScreen#extractContents` is public, so the
terminal can render native controls through `GuiGraphicsExtractor#enableScissor` and a scaled pose within its work
area. `Screen#extractRenderState` covers non-container screens such as Lectern. The terminal maps station slot
clicks into the embedded menu and keeps its own inventory slots and carried stack synchronized. Anvil rename and
beacon power selection need custom payloads because their vanilla packets inspect the active menu type.

## 48. A custom-drawn `Button`, and the order overlapping GUI submissions draw in

Checked against the 26.2 sources (`Button`, `AbstractButton`, `AbstractWidget`, `GuiRenderState`,
`GuiRenderer`). Two facts the terminal's rail tiles and pressed side tabs rest on (`VSPanel.tile`,
`VSPanel.sideTab`).

**Subclassing `Button` keeps the builder.** `Button` is abstract in 26.2; `Button.builder(…).build()` makes a
`Button.Plain`. For a button that draws itself:

```java
// net.minecraft.client.gui.components.Button
protected Button(Builder builder)                                   // NeoForge patch: also applies builder.tooltip
public Button build(java.util.function.Function<Builder, Button> factory)  // on Button.Builder
// net.minecraft.client.gui.components.AbstractButton
protected abstract void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a);
protected final void extractWidgetRenderState(...)  // final: calls extractContents, then handleCursor
```

So `Button.builder(label, onPress).bounds(…).tooltip(t).build(b -> new MyButton(b))` with `MyButton(Builder b) {
super(b); }` keeps the tooltip, click sound, narration and focus handling, and `extractContents` is the whole of
the drawing. `Button.Plain#extractContents` is `extractDefaultSprite` + `extractDefaultLabel` — the vanilla look
is two calls you simply do not make. Use `isHovered()` rather than `isHoveredOrFocused()` for a hover highlight:
a mouse click leaves focus on the clicked widget, so a focus-lit tile stays lit after it is clicked.

**Overlapping submissions stack in submission order, whatever the pipeline.** Every `GuiGraphicsExtractor` call
goes through `GuiRenderState#findAppropriateNode`, which places the new element *above the highest earlier element
whose bounds it intersects* (or one layer up if the previous element's bounds contain it). Within one node
`GuiRenderer` sorts by scissor, then pipeline, then texture — so two elements that do not overlap may draw in
either order, but a `fill` submitted after an intersecting `item` is in a higher node and draws over the icon. That
is what makes "darken the icon of a pressed tab" one `fill` after `graphics.item`, with no `nextStratum` — which
would lift everything submitted after it for the rest of the frame, not just the wash.

## 49. Which container clicks ask `Slot.mayPickup`, and the swap that does not

Checked against the 26.2 sources (`AbstractContainerMenu#doClick`, `Slot`, `Inventory`, `PlayerEquipment`,
`GameTestHelper`). The facts the held Wireless Terminal's slot lock rests on (`TerminalMenu#movesHeldTerminal`,
`HeldTerminalSlot`).

`ContainerInput` is 26.2's name for the old `ClickType`: `PICKUP, QUICK_MOVE, SWAP, CLONE, THROW, QUICK_CRAFT,
PICKUP_ALL`.

**`mayPickup` gates almost everything.** `PICKUP` checks it before taking or swapping with the cursor;
`QUICK_MOVE` returns before calling `quickMoveStack` when it is false; `THROW` and `PICKUP_ALL` go through
`Slot#safeTake` → `tryRemove`, which returns empty when it is false; a bundle on the cursor takes through
`safeTake` too. `allowModification` is `mayPickup && mayPlace(getItem())`.

**`SWAP` does not ask it of the source.** A number key or `F` arrives as `SWAP` with `buttonNum` 0–8 or 40, and
vanilla reads the source with `inventory.getItem(buttonNum)` directly — only the *hovered* slot's `mayPickup` and
`mayPlace` are consulted. So a slot that refuses pickup is still emptied by hovering an empty slot elsewhere and
pressing its hotbar number. Close it in `clicked`: refuse `SWAP` whose `button` is the protected inventory index.

```java
// net.minecraft.world.entity.player.Inventory
public static final int INVENTORY_SIZE = 36;
public static final int SLOT_OFFHAND = 40;
public int getSelectedSlot()                 // the field is private; setSelectedSlot throws off the hotbar
public static boolean isHotbarSlot(int slot)
// net.minecraft.world.entity.player.PlayerEquipment — MAINHAND is inventory.getSelectedItem(), so
// getItemInHand(MAIN_HAND) is always hotbar slot getSelectedSlot()
```

**Slots are replaceable after the fact.** `addSlot` writes `slot.index = slots.size()` and appends to three
parallel lists (`slots`, `lastSlots`, `remoteSlots`); only `slots` holds the `Slot` object. `slots.set(i, s)` with
`s.index = i` changes the slot's behaviour without disturbing sync — the way to lock a slot that
`addStandardInventorySlots` built in a superclass constructor. `Slot.x`/`y` and `container` are public finals.

**A mock player for driving a menu in a gametest.** `GameTestHelper#makeMockServerPlayer(GameType)` returns a
`ServerPlayer` (typed `Player`) that is not in the player list; `makeMockServerPlayerInLevel()` is
`@Deprecated(forRemoval = true)`. A menu can be constructed against its inventory directly and driven with
`menu.clicked(slot, button, input, player)` — attachments (`setData`) work on it.

## 50. A marker component on a stack, and what syncs it

Checked against the 26.2 sources (`DataComponents`, `net.minecraft.util.Unit`, `AbstractContainerMenu`,
`ServerPlayer`, `GameTestHelper`, NeoForge's `ItemResource` and `PlayerContainerEvent`) while moving the keep
list's per-item pin onto the stack (`VSDataComponents#KEPT`, `KeepMarks`, OVERVIEW §7). The mark ended up an
`Integer` (the inventory slot it was made in) rather than the `Unit` below, but the `Unit` shape is still the one
for a pure flag.

**A presence-only component is `Unit`.** Vanilla's own flags are registered exactly this way:

```java
// net.minecraft.util.Unit — an enum with one constant
public static final Codec<Unit> CODEC = MapCodec.unitCodec(INSTANCE);
public static final StreamCodec<ByteBuf, Unit> STREAM_CODEC = StreamCodec.unit(INSTANCE);
// net.minecraft.core.component.DataComponents
UNBREAKABLE = register("unbreakable", b -> b.persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC));
GLIDER      = register("glider",      b -> b.persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC));
CREATIVE_SLOT_LOCK = register("creative_slot_lock", b -> b.networkSynchronized(Unit.STREAM_CODEC)); // not saved
```

`StreamCodec<ByteBuf, Unit>` satisfies `networkSynchronized`'s `? super RegistryFriendlyByteBuf` bound, so the
same two calls work from `DeferredRegister.DataComponents#registerComponentType`. Set it with
`stack.set(type, Unit.INSTANCE)`, test with `stack.has(type)`, clear with `stack.remove(type)`.
`ItemResource#has(DataComponentType)` exists too, and so do `with(type, value)` and `without(type)` (both
also take a `Supplier`, so a `DeferredHolder` goes straight in) for building a resource minus one component.

**Changing a component in place is enough to sync a menu slot — but not from inside a slot listener.**
`broadcastChanges` → `triggerSlotListeners` compares the slot's last copy with `ItemStack.matches`, which includes
components, so mutating the stack a slot holds (no `slot.set`) reaches the client on the next broadcast. No slot
replacement is needed, so a locked slot (§49) is marked the same way as any other.

**A mock server player has no connection.** `makeMockServerPlayer` builds a `ServerPlayer` that never went
through `placeNewPlayer`, so `player.connection` is `null` and `PacketDistributor.sendToPlayer` throws an NPE
inside a menu handler under test. The deprecated `makeMockServerPlayerInLevel()` wires a `Connection` over an
`EmbeddedChannel` and places the player (always creative). The mod's answer was not to use it: a handler that
needs to tell the client something clears the menu's "already sent" flag and lets the next `broadcastChanges`
send it, and a gametest never broadcasts.

**`ContainerListener#slotChanged` shares its copy with the client sync.** `broadcastChanges` makes one memoised
copy per changed slot, stores it in `lastSlots`, passes it to every listener, and then `synchronizeSlotToRemote`
forces the remote record to the *live* stack while sending that same copy. So a listener that mutates the live
stack sends the client the pre-change copy while recording the post-change stack as delivered: nothing differs
on the next broadcast and the client is wrong until the slot next changes. Replace the stack with `slot.set(new)`
instead — the new object differs from both records, and the next broadcast sends it.

```java
public interface ContainerListener {
    void slotChanged(AbstractContainerMenu container, int slotIndex, ItemStack itemStack);
    void dataChanged(AbstractContainerMenu container, int id, int value);
}
// AbstractContainerMenu#addSlotListener: skips a listener it already holds (contains()), else adds it and
// calls broadcastChanges() on the spot
```

**Which menus a listener can reach.** `ServerPlayer#initMenu` is `addSlotListener(vanilla)` then
`setSynchronizer(...)`, and `setSynchronizer` replaces every remote slot record and calls `sendAllDataToRemote`, so
the broadcast that adding a listener triggers is harmless on either side of it. `openMenu`, `openHorseInventory` and
`openNautilusInventory` each call `initMenu` and then post NeoForge's `PlayerContainerEvent.Open(player, menu)`; a
listener added from that event misses only the initial state. The player's own `inventoryMenu` is never "opened": it
is set up by `initInventoryMenu` from `PlayerList#placeNewPlayer` and on respawn, which is
`PlayerEvent.PlayerLoggedInEvent` and `PlayerEvent.PlayerRespawnEvent` (a respawn is a new `ServerPlayer`).
`ServerPlayer#tick` broadcasts only `this.containerMenu` — the open screen's menu, which includes the player's
inventory slots, or `inventoryMenu` when none is open. A menu built with `MenuProvider#createMenu` and never opened
(§47's delegated workstation pages) gets neither the event nor a broadcast unless its host sends one.

## 51. `PlacementInfo` lists one ingredient per slot, not one per distinct ingredient

Checked against the 26.2 sources (`PlacementInfo`, `ShapedRecipe`, `ShapelessRecipe`, `ShapedRecipePattern`)
after the crafting planner was reported to over-craft every recipe whose output is more than one
(`RecipeShape`, OVERVIEW §4.6). The index had assumed the opposite, and every count it built came out as one.

```java
// ShapedRecipe
protected PlacementInfo createPlacementInfo() { return PlacementInfo.createFromOptionals(this.pattern.ingredients()); }
// ShapelessRecipe
protected PlacementInfo createPlacementInfo() { return PlacementInfo.create(this.ingredients); }

// PlacementInfo.createFromOptionals(List<Optional<Ingredient>>) — one entry per grid cell of the pattern
for (Optional<Ingredient> maybe : ingredients) {
    if (maybe.isPresent()) { presentIngredients.add(maybe.get()); slotsToIngredientIndex.add(placementIndex++); }
    else                   { slotsToIngredientIndex.add(-1); }             // EMPTY_SLOT
}
// PlacementInfo.create(List<Ingredient>) — slotsToIngredientIndex is simply 0, 1, 2, …
```

- `ingredients()` has **one entry per non-empty slot**. A chest's is eight planks ingredients; `slotsToIngredientIndex`
  is `0 1 2 3 -1 4 5 6 7`. Nothing is de-duplicated, even when a shaped recipe's key maps several cells to one
  `Ingredient` object.
- So "how many of this does one craft need" is **not** "how many slots point at this index" (that is always one). Group
  the entries yourself; the mod groups by equal item lists (`RecipeShape#of`), which also catches a shapeless recipe that
  names the same ingredient twice as two separate objects.
- Any lookup that goes "grid slot → placement index → my per-ingredient data" needs a translation once entries are
  grouped. `CraftingJobs` reads it from `VanillaRecipeIndex#ingredientOf`.
- An ingredient that is `isEmpty()` makes the whole placement `NOT_PLACEABLE` (`isImpossibleToPlace()` is true), in
  both factories.

## 52. Workstation recipe inputs and physical furnace execution

Verified against the cached 26.2 sources (`Recipe`, `SingleItemRecipe`, `AbstractCookingRecipe`,
`SmithingTransformRecipe`, `SmithingRecipeInput`, `RecipeManager`, `AbstractFurnaceBlockEntity`) for cellar
entry `64cdb534`.

- `Recipe<T extends RecipeInput>` provides `matches(T, Level)`, `assemble(T)`, `placementInfo()` and `getType()`.
- `SingleItemRecipe` uses `SingleRecipeInput(ItemStack)`. Cooking and stonecutting share this input;
  `AbstractCookingRecipe#cookingTime()` supplies vanilla's cooking duration.
- `SmithingTransformRecipe` uses `SmithingRecipeInput(template, base, addition)`. Its placement is
  `PlacementInfo.createFromOptionals(List.of(template, Optional.of(base), addition))`, including empty slots.
  Assembly preserves the base stack's component patch. Smithing trims are separate, input-dependent recipes.
- `RecipeManager#getRecipeFor(RecipeType<T>, I, Level)` returns `Optional<RecipeHolder<T>>`;
  `getRecipes()` returns the collection whose identity changes on reload.
- `AbstractFurnaceBlockEntity` is a real container: slots 0/1/2 are input/fuel/result. Setting input with
  `setItem(0, stack)` resets cooking progress and resolves cooking duration; vanilla's `serverTick` consumes
  fuel, produces output, and records `setRecipeUsed` for later XP payout. Automated output extraction leaves
  that XP bookkeeping in the furnace.
- Fuel validity uses NeoForge's `ItemStack#getBurnTime(recipeType, level.fuelValues()) > 0`, the same test the
  furnace uses. `canPlaceItem(1, stack)` alone is insufficient: it also accepts an empty bucket, which is not
  fuel. Blast furnaces and smokers apply their own fuel-duration scaling during actual furnace ticking.

## 53. Backpack-hosted equipment and workstation controls

Verified against cached Minecraft 26.2 sources and Sophisticated Core's `26.2` source for cellar `a9cc7586`:

- `ArmorSlot(Container, LivingEntity, EquipmentSlot, int, int, int, @Nullable Identifier)` uses
  `ItemStack.canEquip`, limits stacks to one and calls `owner.onEquipItem` from `setByPlayer`.
  Its `mayPickup` rejects survival removal when `EnchantmentHelper.has(stack,
  EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)` is true. `ItemStack.enchant(Holder<Enchantment>, int)`
  supplies binding-curse fixtures. Equipment inventory indexes use `EquipmentSlot.getIndex(Inventory.INVENTORY_SIZE)`.
- Core's `StorageContainerMenuBase` keeps `public final List<Slot> upgradeSlots` separate from vanilla `slots`.
  `addUpgradeSlot` assigns indexes after normal inventory slots and separately synchronizes them. A player-slot
  pickup audit must check both lists; looking only at `slots` omits equipment supplied by an upgrade.
- `EnchantmentMenu`, `StonecutterMenu` and `LoomMenu` have `(int, Inventory)` client constructors. Their screens
  call `menu.clickMenuButton(player, id)` before `gameMode.handleInventoryButtonClick(containerId, id)`.
  Stonecutter and loom recipe selectors are drawn controls, not Screen children. Capturing accepted ids from
  client menu subclasses preserves the native scroll offset while an embedded host uses a custom button payload.
- `LecternScreen` sends button ids directly: previous page 1, next page 2, take book 3 and page jump `100 + page`.
  Its protected `pageBack`, `pageForward`, `forcePage`, `createMenuControls` and `menuControlsTop` let an embedded
  screen supply those intents without closing its backpack host. `removed` unregisters its slot listener.
- `AbstractContainerScreen.extractContents` draws contents without `extractCarriedItem`; the backpack remains
  responsible for the shared cursor. Empty-space native mouse handling can start quick crafting, so embedded
  slot gestures use explicit station indexes and native control dispatch receives an empty local cursor.
- Core's `WidgetBase.setVisible(boolean)` hides both drawing and hit tests. `SettingsTabBase` removes hideable
  children on close and adds them on open. `StorageScreenBase.mouseDragged` first tests each root child's
  `isMouseOver`; the root input listener must retain dragging outside its original bounds and forward release
  to its focused tab.

## 54. Backpack JEI transfer and furnace smelting XP banking

Verified against Minecraft 26.2 cached sources, Sophisticated's `26.2` source and the installed Core jar,
JEI's `26.2` source, and FancyModLoader's `ModList` source:

- JEI `RecipeTransferManager.getHandler` looks up the exact container class and recipe type; it does not walk
  menu superclasses. `RecipeTransferRegistration.addRecipeTransferHandler` replaces that table cell. GUI
  container handlers instead match `registeredClass.isInstance(screen)` and accumulate handlers, so a Core
  `StorageScreenBase<?>` GUI handler augments Backpack/Storage handlers without replacing them.
- `RecipeTransferPayload` adds the selected recipe id and `StripSyncPayload` adds Craft availability. The
  payload registrar protocol is now version `2`, so older peers cannot negotiate incompatible record codecs.
- `ForgePluginFinder` scans `ModList.getAllScanData()` in order; FML builds that list from its sorted mod list.
  Optional `ordering="AFTER"` dependencies therefore make our handler register after Sophisticated's. Core's
  `JeiCraftingContainerRecipeTransferHandlerBase<C, R>` constructor takes `(IRecipeTransferHandlerHelper,
  IStackHelper)` and supplies the normal transfer path for open/first crafting upgrades.
- `Ingredient.test(ItemStack)` evaluates concrete stacks, including NeoForge custom/component ingredients.
  Transfer budgets must retain `ItemResource` components instead of choosing a bare Item that may not exist
  with default components. Core `CraftingUpgradeContainer.setRecipeUsed(ResourceKey<Recipe<?>>)` selects an
  already-matching result; `RecipeHolder.id().identifier()` supplies the requested id.
- `AbstractFurnaceBlockEntity.recipesUsed` is a private
  `Reference2IntOpenHashMap<ResourceKey<Recipe<?>>>`, incremented by `setRecipeUsed` after each real smelt.
  `getRecipesToAwardAndPopExperience(ServerLevel, Vec3)` creates XP but does **not** clear it.
  `awardUsedRecipesAndPopExperience(ServerPlayer)` invokes that method at the player's level/position, awards
  recipes and criteria, then clears the ledger. `FurnaceResultSlot.checkTakeAchievements` calls the latter
  **before** `EventHooks.firePlayerSmeltedEvent`, so that event is too late to intercept the earned ledger.
- Vanilla cooking XP is `floor(smeltCount * recipe.experience())`, plus one with probability equal to the
  fractional part. `ExperienceOrb.award` may merge into existing orbs without an entity-join event, so furnace
  banking uses the ledger directly rather than relocating/catching its award orbs. A narrow access transformer
  exposes `recipesUsed`; collecting and retiring it once avoids duplicate payouts. Overflow uses vanilla orbs.
- `ContainerListener.slotChanged(AbstractContainerMenu, int, ItemStack)` reports already-required menu slot
  changes; furnace output is slot 2. `addSlotListener` lets remote furnace menus collect on output changes
  without a new block ticker. The listener checks that its captured remote session is still selected.

## 55. Backpack matching-result chooser foreground and coverage

Verified against Sophisticated Core's cached `26.2` source and installed `26.2-1.4.102.2285` jar:

- `CraftingUpgradeTab` implements `IForegroundRenderable`; `UpgradeSettingsTab` itself does not expose
  `extractForeground`. `UpgradeSettingsTabControl.extractForeground` invokes only children implementing that
  interface, after the storage screen's normal contents. A custom chooser must implement it explicitly.
- `CraftingUpgradeContainer.getMatchedCraftingResults()` returns the real matching output stacks.
  `selectCraftingResult(int)` validates the index and sends Core's selection update; previous/next methods wrap
  only when multiple outputs match. Selecting an output does not execute crafting or consume inputs.
- `StorageScreenBase.isHovering` consults `UpgradeSettingsTabControl.slotIsNotCoveredAt`, which asks every
  upgrade tab. Core's native crafting chooser overrides this to prevent interaction with slots behind its
  popup. The custom chooser combines that hook with root click dispatch and its own JEI hover identity.
- Core's `getUpgradeSlotsRectangle()` returns screen-coordinate `Rect2i` bounds beginning at
  `leftPos - UPGRADE_INVENTORY_OFFSET - (upgradeSwitches.isEmpty() ? 0 : 4)` and `topPos`, with the native
  upgrade rail's full height. Minecraft 26.2 `Rect2i.getX/getY/getWidth/getHeight` expose those bounds.
  Compact placement can use the area below the rail while still protecting its switches and upgrade slots.

## 56. JEI crafting display placement

Verified against JEI's official `26.2` source, `Library/.../gui/helpers/CraftingGridHelper.java`, for cellar
`d142d7fb`. `createInputSlots` always declares nine views, including blanks. Shapeless recipes use a 1×1
display for one ingredient, 2×2 for two through four, and 3×3 for five through nine. `getCraftingIndex`
centres one-column and one-row patterns and offsets 3×2 patterns down one row. The terminal's top-left
row-major placement is valid for crafting but cannot be reused when choosing JEI's missing-ingredient views.

## 57. Backpack player-slot deposit input and validation

Verified against Sophisticated Core's official `26.2` source, `client/gui/StorageScreenBase.java`:
`isMouseOverSlot(Slot, double, double)` is public and delegates to `isHovering`, including modal-overlay and
upgrade-tab coverage checks. Use this rather than the previous frame's hovered-slot cache to identify a
player-inventory shift-click. `Slot.container`, `index`, `mayPickup(Player)`, `setByPlayer(ItemStack)` and
`setChanged()` are the existing inventory API used by the standalone terminal as well. Core's actual backpack
owner slot refuses pickup; server validation must recheck that permission and reject crafting result slots.
`ScreenEvent.MouseButtonPressed.Pre.getMouseButtonEvent()` exposes coordinates, button and modifiers and can
cancel native handling after sending a request; this is also the existing workstation input path.

## 58. Invisible Core title label blocks backpack search hit testing

Verified against official Sophisticated Core `26.2` source:
`SettingsTabBase.addLabel` adds a `Label` before the custom hideable children, even when its title is empty.
The label's `maxWidthSupplier` spans the tab header; `Label.isMouseOver` checks that supplied width and
`font.lineHeight`, not the text's width. `CompositeWidgetBase.mouseClicked` tries only the first child returned
by `getChildAt` and does not continue when that child's click returns false. The empty label therefore masks
most of the custom EditBox. Excluding decorative labels in the terminal tab's `getChildAt` restores the actual
search child's click, focus and drag paths; the real native crafting slots retain the unhandled-click fallback.

## 59. Native backpack return context

Verified against official Sophisticated Backpacks/Core `26.2` sources and the installed Backpacks
`26.2-3.25.92.2105` API. `BackpackContainer.getBackpackContext()` returns its native item/block/sub-backpack
context. Reopening uses `SophisticatedMenuProvider(MenuConstructor, Component, false)`, constructs a new
`BackpackContainer(int, Player, BackpackContext)`, and writes the context into the opening buffer.
The installed build exposes `BackpackContext.toBuffer(FriendlyByteBuf)`; recent official source also exposes
`toBuffer(FriendlyByteBuf, Player)` for linked-storage snapshots. Select the available signature reflectively.
Before reopening, `canInteractWith(Player)` and the resolved wrapper's `getContentsUuid()` check access and identity.
The installed-mod game test covers resize, a substituted backpack, the original crafting grid and session cleanup.

## 60. Backpack contents and upgrade preservation during manual Uncraft

Official `BackpackWrapper.fromStack(ItemStack)` resolves the UUID-backed wrapper. Core
`InventoryHandler.getInternalStack(int)` exposes hidden/partitioned stacks; `setStackInSlotInternal(int, ItemStack)`
updates those contents and their normal save notifications without a partition rejecting the clear.
`IStorageWrapper.getUpgradeHandler()` provides the installed upgrade stacks. Snapshot all items and upgrades
before clearing any slot, then return the exact component-bearing stacks after extracting the source backpack.
Fresh stacks with no contents UUID need no handler initialization. Real-backpack regression verifies a named
diamond stack and linked terminal upgrade survive Uncraft with full network/player storage and cannot be paid twice.

Official backpack recipe costs are eight iron/gold/diamonds per upgrade, one whole netherite ingot for smithing,
and four leather/four string for the base teardown; ordinary returns use the configured efficiency.
The five optional uncraft JSON files are guarded by `neoforge:mod_loaded` and the salvage-enabled condition.
Newer Core registers `sophisticatedcore:linked_storage_endpoint`, whose `LinkedStorageEndpointData` contains
`UUID groupId` and `UUID endpointId`. `BackpackWrapper.fromStack` can resolve the group's canonical host for
such an item; refuse Uncraft before calling that wrapper rather than unloading a shared group inventory.

## 61. Inventory Essentials shift-drag quick-move path

Verified against TwelveIterations/InventoryEssentials official `26.2` sources:
`InventoryEssentialsClient.onMouseDrag` calls `InventoryControls.dragTransfer`; its client implementation calls
`MultiPlayerGameMode.handleContainerInput(menuId, slotIndex, 0, ContainerInput.QUICK_MOVE, Player)` directly.
The server-supported controls inherit this drag path. It never emits a new mouse press, so a
`ScreenEvent.MouseButtonPressed.Pre` hook cannot redirect it. Minecraft 26.2's cached source confirms that
`handleContainerInput` performs local prediction and sends the native click afterward. A client-only HEAD
injection redirects eligible System quick-moves before both, using the existing validated slot-transfer payload.
Backpack mode, other menus, result slots and carried-item gestures continue natively. Live gesture testing remains required.

## 62. Mouse Tweaks bypasses the game-mode quick-move hook

Verified against YaLTeR/MouseTweaks official `master` sources and the installed 26.2-2.31 jar's matching
`GuiContainerHandler.clickSlot` signature/call: shift-drag invokes
`AbstractContainerScreenAccessor.mousetweaks$invokeSlotClicked(Slot, int, int, ContainerInput.QUICK_MOVE)`.
Virtual dispatch reaches Sophisticated Core's overridden `StorageScreenBase.slotClicked`, whose private
`handleInventoryMouseClick` predicts through `menu.clicked` and sends `ServerboundContainerClickPacket`
directly. It never calls `MultiPlayerGameMode.handleContainerInput`. Core's official `26.2` source and
installed 1.5.6.2385 signatures agree on both methods. Intercepting only the game mode therefore leaves this
second path unprotected, even when Inventory Essentials is installed too.

The optional client-only `@Pseudo` string-target mixin now cancels eligible System quick-moves at Core's
`slotClicked` HEAD using the same authenticated transfer as the game-mode hook. Neither native prediction
nor its packet can run afterward. Twelve eligible-transfer probe lines per launch identify `screen`,
`game_mode` or `mouse_press` in the live log; they do not run per tick. The user confirmed ordinary Shift-click
works but Shift-drag fails with Portion 4; attribution to this second path awaits the live Portion 5 retest.

## 63. Item count decorations are unconstrained text

Verified against the cached Minecraft/NeoForge 26.2 `GuiGraphicsExtractor` source: `itemDecorations(Font,
ItemStack, int, int, String)` draws the native durability bar, cooldown, count and NeoForge item decorators.
Its private `itemCount` right-aligns at x+17 without fitting the text to the icon. Passing an empty string
suppresses visible count text while retaining the other decorations. `Font.width(String)` measures active
glyphs, `Font.lineHeight` is public, and the extractor pose supports push/translate/scale/pop.

`VSPanel.countedItemDecorations` now draws the native decorations with empty count text, then scales only
the network count. Its default scale is 0.75, reduced as needed for the measured width plus one shadow pixel;
the complete label stays inside the sixteen-pixel icon. `ItemCountText` covers K/M/B/T/Q/E and rounding
promotes units instead of creating 1000K. Exact values remain in hover tooltips.

## 64. Hub container names require item display-name arguments

Verified in Sophisticated Storage's official `26.2` `WoodStorageBlockItem.getName` / `getDisplayName` and
`assets/sophisticatedstorage/lang/en_us.json`: barrel and chest translations contain two `%s` placeholders.
`Block.getName()` supplies neither. `ItemStack.getHoverName()` invokes the block item's display-name method,
which supplies two arguments even when no wood is selected. Hub dominant-container names now use that path.
The real-mod game test asserts both translation arguments exist. Hub priority columns also now use separate
clipped baselines instead of two seventeen-pixel columns; full values remain in tooltips.

## 65. Insert fallbacks share one transaction

An index snapshot reports potential capacity; a real handler may reject it because of locks, filters or
changes since scanning. A three-round replan limit therefore cannot guarantee reaching a later accepting
chest. `InsertPlanner.withFallbacks` orders both passes once and retains every destination, with independent
request-bounded capacity caps. `NetworkRouter` stops execution once satisfied and records actual movement.
All attempts share one root transaction, including simulation, so later fallback attempts see earlier
inserts and cannot count the same capacity twice. Each candidate is tried at most once per pass; there is
no retry loop or per-tick network walk. Touched clusters refresh after commit.

## 66. Confirmed salvage can invoke a native linked grindstone

Verified against cached Minecraft/NeoForge 26.2 `GrindstoneMenu`: slot 0 is input, slot 2 is result;
setting an input computes output through `CommonHooks.onGrindstoneChange`. Result `Slot.onTake` invokes
`CommonHooks.onGrindstoneTake`, awards native XP at the station via `ContainerLevelAccess`, and clears inputs.
Preview uses copied inputs without taking a result. Commit owns one physical source before native take,
rechecks output, then delivers the already-resolved productive salvage yield. Refused native takes return
the source. Manual queue edits find the adopted grindstone; periodic preview only validates that cached
station. Automation keeps the base resolver's enchantment refusal.

`StationSession.withInlineSelection` scopes synchronous orb capture to the actual participant and Tool Link,
restores previous selection in `finally`, and changes neither menu nor reach. Bank overflow remains real
orbs. Protocol version 7 covers the new preview-warning enum member. The real-world regression checks
warning transmission, preview non-mutation, materials, native banked XP, repeated attempts and overflow.

## 67. Easy Anvils replaces block and menu identifiers

Verified against Fuzss/easy-anvils official `26.2.x` sources: `BlockConversionHandler` registers converted
blocks as `easyanvils:<original namespace>/<original path>`; `ModRegistry` registers menu `easyanvils:repair`.
`ModAnvilMenu` extends `AnvilMenu`, retains native slot layout and persistent block-entity inventory, and has
a standard `(int, Inventory)` client constructor. `ModAnvilScreen` extends `AnvilScreen`; its EditBox and
existing terminal rename payload work with the native delegate. Its own rename packet ignores a non-anvil
active host menu, so the terminal's validated inline rename path performs the server update.

Both block and menu namespace gates now admit this known compatible native menu. Other modded menus retain
the existing fallback. The isolated runner loads the profile's Easy Anvils and PuzzlesLib jars and checks
the actual converted block, native menu identity, input, rename, result take and return to terminal.

## 68. Hub tab width needs an upper bound

The Hub tab strip previously allocated each natural label width plus padding and only distributed positive
spare space. It never contracted when measured widths exceeded the panel. `TabWidths.fit` now divides the
fixed content width, excluding gaps, while retaining at least 24 pixels per Hub tab. Natural label widths
are retained when they fit; wider labels share the remaining width proportionally. `VSPanel.tab` already
clips labels to tab width minus six pixels. The Hub tooltip pass now reveals each complete translated name.
Bounds and selectable areas are covered with normal, wide and extreme-width inputs without loading Minecraft.

## 69. Cluster input shared both drawing and click space with settings

The user's screenshot showed the filter EditBox at content y30..42 overlapping settings text at y32.
`HubClusterLayout` now supplies shared drawing and hit bounds: mode/components, sticky/guard and void/strategy
occupy separate bounded rows; search starts at y64 and the list at y84. Labels clip within their own column
and reveal complete values in hover. The Hub's content click handler previously consumed the search/picker
area before native widget dispatch; those widget hit areas now reach `super.mouseClicked` first.

## 70. Chainmail material costs use valid item-stack templates

`ItemStackTemplate.create` validates its item's maximum stack size. A single 72-nugget template is invalid;
the chainmail chestplate recipe therefore expresses 64+8, and `addTeardownReturns` aggregates identical
resources before lossy rounding. Explicit nugget costs are 45/72/63/36 for the four armour pieces. Base
teardowns share the one-part floor for nearly broken gear and supply salvage costs when no crafting recipe
exists. Upgrade chains still require manual Uncraft and never become an automatic downgrade.

## 71. Native automatic grinding and honest Auto status

Portion 8 used the following API, superseded by §72 after a profile networking crash.
Verified in the bundled NeoForge 26.2 sources: `FakePlayerFactory.getMinecraft(ServerLevel)` supplies a native
`ServerPlayer` actor whose packet and system-message methods are no-ops. Automated grinding uses this actor
only for native preview/take hooks. Extraction and material returns still have no player inventory fallback.
Scoped `StationSession` capture banks native grindstone XP and restores its prior session; the adopted link
must still belong to the active network. Auto's explicit Grind flag defaults false and is saved in settings.

The old executor called a resolver that always read the server default threshold, ignoring each bench's
configured value. Execution and preview now pass the same per-bench threshold. Auto caches matching damaged
resources and adopted station, keys the cache by network, and rotates at most 32 attempts per operation.
Its cursor survives refresh; resetting it starved valid loot behind large sets of protected resources.

`SalvageAutomationPayload` carries actual gate state, bounded preview eligibility/yields/skips, processed
count, last source and XP. Preview resolves at most 128 resources while open and never takes output.
`BlockEntity.saveWithFullMetadata(HolderLookup.Provider)` and `loadStatic(BlockPos, BlockState, CompoundTag,
HolderLookup.Provider)` cover settings/progress reload. `RegistryFriendlyByteBuf(ByteBuf, RegistryAccess)`
covers roundtrips for status and settings codecs. Protocol version 8 covers the new fields/actions/payload.

Direct Claim XP temporarily selects the currently adopted grindstone and uses existing `StationXp.claim`;
its validation checks the open bench and shared network. It restores the player's previous station selection,
and repeated claims cannot pay twice. Clear pauses Auto before removing filters, so clearing an enabled block
list cannot silently broaden active processing.

## 72. Automatic grinding must not construct a server packet listener

The user's `crash-2026-10-13_16.48.05-server.txt` identifies `FakePlayerFactory.getMinecraft` from Auto preview.
On NeoForge 26.2.0.90 with Foxified Networking 0.2.0+mc26.2, constructing FakePlayer's packet listener invokes
`ServerPlayNetworkAddon` and `ChannelAttributes.getOrCreateCommonChannels` before a connection channel exists.
The resulting null-channel exception crashes the integrated server. The bundled 26.2.0.63 source and
[NeoForge's source](https://github.com/neoforged/NeoForge/blob/26.2.x/src/main/java/net/neoforged/neoforge/common/util/FakePlayer.java)
confirm FakePlayer constructs that listener in its constructor; suppressing later packet sends cannot fix it.

Verified in cached Minecraft 26.2 sources: `Player(Level, GameProfile)` constructs its inventory/menu without
a server packet listener. Its abstract `gameMode()` returns `GameType`; `IPlayerExtension.isFakePlayer()` is
overridable. `GrindstoneMenu` accepts `Inventory`, and native result `Slot.onTake` plus NeoForge's
`GrindstoneEvent.OnTakeItem.getPlayer()` use `Player`, not `ServerPlayer`. Salvage now reuses an unjoined,
unticked plain Player per level, marked fake and released on level unload. Both Auto preview and execution
use it; physical extraction and material routing still pass no player inventory fallback.

Scoped station XP capture accepts this Player identity. It banks native orbs without sending packets; only
real ServerPlayers receive immediate notifications. The ordinary menu sync reports the bank to viewers.
Cancellation still returns the owned source, and a full bank leaves the native XP orbs in the world.
The new isolated regression checks off/on previews, canceled native take, hook identity, exact hook XP,
overflow conservation and scope cleanup. `GameTestMainUtil` supports `--tests <namespaced selector>`;
`-PvstorageGameTests=...` selects it and `-PvstorageNetworkingTestJar=...` copies one exact networking library
into the opt-in isolated dependency runner.

## 73. Focused filter keys cannot fall through to container shortcuts

Verified in cached `EditBox` and `AbstractContainerScreen` sources: ordinary letters are inserted by
`charTyped(CharacterEvent)`, while `EditBox.keyPressed(KeyEvent)` can return false for that physical key.
`AbstractContainerScreen.keyPressed` then handles the inventory binding by closing the screen. Salvage and
automation-node filter fields now forward focused non-Escape keys to EditBox and return true regardless of
its result, matching the existing Hub, terminal and backpack behavior. Picker navigation and Escape retain
their earlier dispatch order. This fixes the inventory binding even when rebound from E.

## 74. Inventory terminal keys use server-owned source grants

The existing client mapping already verifies the 26.2 `KeyMapping` constructor/category and conflict contexts.
Opening keys use `KeyConflictContext.IN_GAME` plus `ClientTickEvent.Post`/`consumeClick`; focused screen
actions still use `matches(KeyEvent)`. `OpenTerminalPayload` carries only a wireless/backpack gesture.
The server requires the ordinary inventory menu with an empty cursor before discovering actual owned items.
Source grants capture the chosen item components or backpack identity, recheck normal wireless reach, and
survive terminal resize. A removed/relinked source cannot fall back to a second held terminal. The server
sends `TerminalSourcePayload` to mirror source-slot locking in client prediction; protocol is now 9.

## 75. Curios 16.0.0+26.2 equipped sources and slot data

Verified in [Curios' official 26.2 source](https://github.com/TheIllusiveC4/Curios/tree/26.2):
`CuriosApi.getCuriosInventory(LivingEntity)` returns `Optional<ICuriosItemHandler>`. Its equipped map exposes
`getStacksHandler(identifier)`, `getStacks()` and active states. Only actual active stacks are read, and a
grant rechecks the same identifier/index after resize. The dedicated slot uses `curios/slots/*.json`, with
size, icon, tag validator and entity assignments in one definition (`entities: ["minecraft:player"]`).
Its item validator reads `curios:vstorage_terminal`; generic-slot support also uses `curios:curio`.
Both wireless variants are tagged, and no optional API is linked when Curios is absent.

Mock game-test players never pass Curios' normal login initialization. The public capability `reset()`
initializes native slot configuration; the capability is `CurioInventoryCapability`, not the underlying
`CurioInventory` attachment. The regression then checks the actual data-defined slot, native tag validity,
full terminal opening, resize and equipped-source removal. This test passes with the profile's Curios jar.

## 76. A backpack upgrade key opens a full menu without a transient backpack screen

Verified in [Backpacks' official 26.2 source](https://github.com/P3pp3rF1y/SophisticatedBackpacks/tree/26.2):
`PlayerInventoryProvider.runOnBackpacks(Player, BackpackInventorySlotConsumer)` visits native inventory
handlers, including equipped integrations. The nested callback accepts `(ItemStack, String handler,
String identifier, int slot)`. `BackpackContext.Item(String, String, int)` resolves the real wrapper/context.
Core's `UpgradeHandler.getSlotWrappers()` exposes installed wrappers; enabled terminal wrappers supply links.
No client link/context is trusted, and no native backpack menu needs opening on the way to the full GUI.

Native contexts, contents UUID and the current upgrade link are rechecked through the source grant. Source
inventory/equipment slots are protected, and the same native return context is restored after resize. Existing
`BackpackReturnTarget` supports both context buffer signatures (§66). The profile regression puts an
unupgraded bag first, opens the later upgraded bag, protects it, resizes, returns to the exact native context,
reopens and removes its upgrade to prove access revocation.

## 77. TrashSlot 26.2.0.2 has a native per-menu layout API

Verified in [TrashSlot's official 26.2 source](https://github.com/TwelveIterationMods/TrashSlot/tree/26.2) and
the shipped Balm API: `RegisterTrashSlotContainerLayoutsEvent.EVENT.register(Consumer)` runs after layout
reload. `registerLayout(MenuType, TrashContainerLayout)` selects a native menu's layout. Its
`TrashSlotContainerContext.screen()` exposes the screen, while `ScreenBoundsProvider.SCREEN_ID` is the
anchor used by native snaps. Override that bound with the actual player inventory card derived from real
slots and the screen's padding. Delegate native snaps, availability and defaults rather than moving only
an icon or deleting the slot. Terminal/Hub/Artisan/Armory have detached cards; Node/Salvage retain full frames.
Minecraft's verified accessors are `getLeftPos/getTopPos/getImageWidth/getImageHeight`; old GUI aliases are
deprecated. These are client-only optional classes behind a ModList guard.

## 78. FTB Library 26.2.0.6 sidebar origins, hitboxes and exclusions must move together

The user's Cellar answer identifies FTB Library, superseding the original JEI attribution. Verified against
[FTB's official feature/26.2 source](https://github.com/FTBTeam/FTB-Library/blob/feature/26.2/common/src/main/java/dev/ftb/mods/ftblibrary/sidebar/SidebarGroupGuiButton.java)
and the shipped jar: `SidebarGroupGuiButton.updateWidgetSize()` computes its corner position from physical
window dimensions; `extractContents(GuiGraphicsExtractor,int,int,float)` draws using `xRenderStart` and
`yRenderStart`. Widget X/Y drive its native hitbox, and static `lastDrawnArea` reports recipe-viewer exclusion.
An optional pseudo mixin refreshes native size at render time, then shifts all these coordinates together
when occupied Cellar cards or Tool Link panes intersect. Native corner preferences and edit settings survive.

The pure `OverlayPlacement` candidate search picks the nearest free visible rectangle and leaves an already
free corner stable. Four unit cases cover corners, expanded panes, detached-card gaps and no-fit screens.
The latter preserves FTB placement rather than silently hiding buttons. Side terminal bounds reuse Core's
verified `UpgradeSettingsTabControl.children()` and terminal tab geometry. Actual rendering/editing and
TrashSlot drag/snap behavior still need the user's client; headless tests do not claim visual verification.

## 79. Embedded native screens can overwrite TrashSlot's global GUI state

Verified against [TrashSlot's official 26.2 source](https://github.com/TwelveIterationMods/TrashSlot/blob/26.2/common/src/main/java/net/blay09/mods/trashslot/client/TrashSlotGuiHandler.java),
the installed 26.2.0.2 jar and cached patched Minecraft `Screen`: `Screen.init(int,int)` posts screen-init
events even when the screen is only an embedded Tool Link child. TrashSlot's `onScreenInit(Screen)` stores
one static `currentContainerSettings` and `trashSlotComponent`. Its `onBackgroundDrawn(Screen,
GuiGraphicsExtractor,int,int,float)` then renders that component with the callback screen's pose and slots.
Initializing or rendering a local-origin workstation can therefore replace the real terminal/backpack's
state and draw a detached overlay in the clipped child viewport.

Mark children before `init`, retain weak screen references, and exclude marked children from TrashSlot init,
render, mouse and key callbacks. Top-level native workstation screens remain ordinary TrashSlot owners.
The native mouse callbacks return boolean cancellation; skipping a child returns false. Optional pseudo
mixins target exact native signatures and remain in the client mixin list.

## 80. TrashSlot saved snaps do not automatically recompute coordinates after layout changes

Verified in the same official source: `TrashSlotComponent.update(int,int)` resolves snap X/Y only while
dragging; `drawBackground(GuiGraphicsExtractor)` reads `ContainerSettings.slotX/slotY` relative to its owner
and uses the saved snap only to choose a sprite. `ContainerSettings` has public snap/X/Y getters and setters.
`Snap.x/y(TrashSlotContainerContext,int)` return optional absolute coordinates. Range providers return empty
when an old coordinate is outside the resized edge; constant/corner providers derive current bounds.

Refresh a saved snap before native update when neither dragging nor holding the left mouse button. Limit
this to our detached-card layouts and Core's native `SophisticatedContainerLayout`. If an edge range rejects
old coordinates, resolve the whole default snap and its visual together. A null snap denotes free placement
and is preserved. Visibility/lock preferences and native drag saving are unchanged.

Core's [official 26.2 layout](https://github.com/P3pp3rF1y/SophisticatedCore/blob/26.2/src/main/java/net/p3pp3rf1y/sophisticatedcore/compat/trashslot/SophisticatedContainerLayout.java)
already registers backpack/player-inventory snaps; do not replace that integration. The affected profile's
`sophisticatedbackpacks:backpack` record was explicitly disabled. Restoring only that visibility flag is a
separate, backed-up profile repair, not a forced default in mod code.

## 81. Terminal defaults and shared opening gestures

Cached Minecraft `InputConstants` defines `KEY_V = 86`; existing NeoForge key mappings accept it with the
IN_GAME conflict context. Drain both terminal mappings before sending one request, so a shared V press
cannot race two opens. The server's ordinary inventory/Curios route quietly tries the guarded backpack
source discovery when no wireless source exists. A separately assigned backpack-only key stays specific.
The payload shape and protocol version 9 are unchanged.

## 82. Collect serialization errors instead of accepting a partial block save in tests

Cached patched Minecraft sources expose `TagValueOutput.createWithContext(ProblemReporter,
HolderLookup.Provider)`, `buildResult()`, and `BlockEntity.saveWithFullMetadata(ValueOutput)`.
`ProblemReporter.Collector.isEmpty()` and `getReport()` expose codec failures that ordinary convenience
save calls only log. `ItemResource.CODEC` rejects `ItemResource.EMPTY` (air). An untouched Salvage Bench
must omit its optional `last_processed` field; load already defaults an absent field to EMPTY.
The world regression now rejects any serialization problem for both untouched and active benches, and
round-trips actual last-item/count progress after processing.

## 83. Slot item origins and visible 18px cell bounds differ by one pixel

Our existing slot drawing used `(slot.x - 1, slot.y - 1, 18, 18)`, while menus treated the item origin as the
cell's outer origin. That leaves one less pixel at top/left and one extra at bottom/right. Include a shared
`SLOT_INSET = 1` in inventory/equipment item origins, keeping well rectangles fixed. Core's terminal tab must
apply the same inset to both its real equipment slots and drawn cells. Center detached cards independently
of the wider network panel, moving server/client slot X, label, equipment and keep controls together.
Pure regressions cover every terminal width, multiple panel paddings and equal opposing visible margins.

## 84. Native slab/stair models crop away cut-edge borders

The whole-face fitting workaround below was rejected in live testing because it stretches texture and
does not join partial shapes. It is superseded by the shared surface mesher in §86; its five parents and
validator are removed. The native UV/template signature observations remain valid.

Verified against the cached official Minecraft 26.2 client jar: `block/slab`, `slab_top`, `stairs`,
`inner_stairs` and `outer_stairs` use cropped UV rectangles for partial faces. Switching from borderless
material to a framed texture alone still loses edges at those cuts. Five custom parents keep all geometry,
cullfaces, particle references and item transforms, fitting the whole framed sprite to every rectangular
face instead. The parity-check script compares all non-UV fields with the official parents and checks full
sprite extents on every face. Existing vanilla blockstate generators retain slab type and stair rotations.

Cached `ModelTemplate(Optional<Identifier>, Optional<String>, TextureSlot...)` uses its suffix in
`create(Block,TextureMapping,BiConsumer<Identifier,ModelInstance>)`. Empty suffix preserves the default model
name; `_top`, `_inner` and `_outer` preserve the existing generated blockstate/item references.

## 85. Test generated mining tags through native tool behavior

Cached `ItemStack` exposes `getDestroySpeed(BlockState)` and `isCorrectToolForDrops(BlockState)`. The new
world regression iterates `VSBlocks.BLOCKS.getEntries()` and checks loaded pickaxe/axe tags plus actual wooden
pickaxe speed and drop eligibility. This catches missing generated tags as well as wood-era classification.
Datagen emits an empty axe contribution and includes every registered mod block in the pickaxe contribution;
vanilla tags are not replaced and no tool-tier tags are added.

## 86. Native half-block shapes and one-to-one surface UVs

Verified in cached 26.2 sources: `BlockState.getShape(BlockGetter,BlockPos)` accepts
`EmptyBlockGetter.INSTANCE` and `BlockPos.ZERO`; `VoxelShape.toAabbs()` exposes native occupied boxes.
Full blocks and every native slab/stair state align to the half-block grid. `SlabBlock.TYPE` distinguishes
BOTTOM/TOP/DOUBLE; `StairBlock.FACING`, `HALF` and `SHAPE` describe all rotations and corner forms.
Native state adapters cache eight-octant masks; immutable four-long keys hold 27 neighbour masks.

Surface generation checks occupied-to-empty transitions at planes 0/8/16. Each plane has a small 4x4
coplanar half-cell region so a neighbour can cover only half an edge. Existing five connected copper tiles
supply field, edge and corner samples. Every patch's UV span equals its physical span. Full faces retain
the earlier connected-tile shortcut; partial rectangles use fixed-width strips and irregular contours use
greedy affine patches. No native stair-element overlap or stretched whole-face texture is retained.

`BakedQuad` has an overload accepting four `Vector3fc` positions, four packed UVs, `Direction` and
`MaterialInfo`, supplying unspecified normals/default colors. `UVPair.pack` and `TextureAtlasSprite.getU/V`
use fractional atlas coordinates as already verified in `ConnectedBasePart`. Native face UV axes are
DOWN `(x,-z)`, UP `(x,z)`, NORTH `(-x,-y)`, SOUTH `(x,-y)`, WEST `(z,-y)`, EAST `(-z,-y)`.
Their outward winding is `(u0,v0),(u0,v1),(u1,v1),(u1,v0)`, covered by a pure regression.

`ModelInstance` extends `Supplier<JsonElement>`, so data generation can supply the same isolated mesh as
explicit JSON elements. Child elements replace native parent geometry while inheriting its item transforms.
Zero-thickness single-face elements represent patches; only boundary planes receive matching cullfaces.
The validator compares their entire pixel coverage with official native volume, rejecting duplicate/missing
faces and any difference between physical/UV spans. All native stair/slab states and neighbour-only geometry
key changes are covered by a world regression. Client rendering itself still needs the user's live check.
