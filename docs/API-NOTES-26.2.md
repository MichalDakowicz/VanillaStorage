# Minecraft 26.2 / NeoForge 26.2.0.63 — API notes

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
