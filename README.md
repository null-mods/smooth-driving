# Smooth Driving

## What the captures show

**150 s drive.** Chunk integration appears in 28% of measured updates and in 41 of the 48 that went over 33.3 ms. Worst case: 107 km/h, 654 ms between updates, 637 ms inside one `IsoChunk.doLoadGridsquare()`. Two other stalls had no chunk work (533 ms game logic, 235 ms in `renderInternal()`). Ignoring those.

**60 s capture, 1,634 chunks.** Only 14 took 20 ms or more:

- `loadGridSquareIfNeeded()`: 10 chunks, 9 of them with `ItemPickerJava` generating loot. Most common cause.
- `BaseVehicle.addToWorld()`: 2 chunks (one waiting on the render thread during shader creation).
- `IsoMetaCell.checkAnimalZonesGenerated()`: 1 chunk.
- `AnimalPopulationManager.addChunkToWorld()`: 1 chunk, the big one: 626 of 655 ms for chunk (960, 1024), with `IsoAnimal` opening an animation XML.

## Animals, chunk (960, 1024), first pass

Second run started 100 tiles farther east (1,593 chunks).

| | v2 | v3 |
|---|---:|---:|
| Speed | 107.3 km/h | 100.3 km/h |
| Time between updates | 654.62 ms | 529.26 ms |
| `IsoChunk.doLoadGridsquare()` | 632.53 ms | 519.36 ms |
| `AnimalPopulationManager.addChunkToWorld()` | 626.30 ms | 514.05 ms |

Same game logic, no optimization. The 19% gap is probably noise, but it is one sample each, so repeat runs before trusting any before/after.

v3 breakdown of the 514.05 ms: 3 `AnimationSet.Load()` calls 285.17 ms, 8 `IsoAnimal` constructors 225.36 ms outside them, other 3.51 ms. Inside the 285.17 ms, 87 `PZXmlUtil.parseXmlInternal()` calls take 242.88 ms (85.2%).

It is a first-time cost: second pass through the chunk took 1.26 ms, and chunk (992, 1000) built 11 animals with no animation loading in 13.72 ms.

## Loot in v2 and v3

The profiler doesn't time `ItemPickerJava` itself. It times direct calls inside `doLoadGridsquare()`, so "loot" below means `loadGridSquareIfNeeded()` (LG), which also holds other per-square work. The only proof that loot is inside it is one stack sample per slow chunk.

| | v2 | v3 |
|---|---:|---:|
| Chunks | 1,634 | 1,593 |
| `doLoadGridsquare()` total | 3,669.6 ms | 2,734.5 ms |
| LG total | 737.0 ms (20%) | 177.6 ms (6%) |
| LG calls (squares) | 124,288 | 107,648 |
| Chunks of 20 ms or more | 14 | 7 |
| Of those, led by LG | 10 | 2 |
| Of those, `ItemPickerJava` in the sample | 9 | 1 |
| Frames over 33.3 ms | 76 | 15 |

Why v3 looks so much better: it starts about 12 chunks (~100 tiles) farther east and skips the town. All 9 loot chunks in v2 are at x 903-916, in the first 17 s, at 19-59 km/h. LG per 5 s bucket in v2 is 233 / 299 / 171 ms during that stretch, then close to nothing. Not a warm-up effect: it stays high for the whole town and drops when the town ends.

Each loot chunk is mild: 23-51 ms of chunk time, 40-107 ms between updates. The samples show the loot code walking lookups (leaf frames `HashMap.getNode`, `Objects.equals`, string concatenation) under `rollContainerItemInternal`, `getLootType`, `getActualSpawnChance`, `getLootModifier`, `tryAddItemToContainer`. v3's one loot chunk is (917, 1016), 30.8 ms.

Same chunks in both runs (1,189 in common; 15 had more than 3 ms of LG in either):

| Chunk | v2 LG | v3 LG |
|---|---:|---:|
| (918, 1016) | 14.7 ms | 15.0 ms |
| (915, 1021) | 11.9 ms | 11.6 ms |
| (918, 1025) | 16.2 ms | 14.6 ms |
| (917, 1016) | 19.0 ms | 26.2 ms |
| (915, 1020) | 34.2 ms | 19.5 ms |
| (914, 1024) | 13.9 ms | 1.8 ms |
| (937, 1016) | 2.0 ms | 11.1 ms |

Reads as: mostly repeatable per chunk, so the content of the chunk drives it, but with spikes that move around. In a loot chunk a single square can take 10-30 ms (max call 29.7 ms in (908, 1025), out of 40 ms). Number of squares is a weak predictor (correlation of calls vs LG time 0.35 in v2, 0.24 in v3).

What this says about priority:

- Loot makes many small hitches (2-3 dropped frames each) and only in dense areas. The animal stall is 500+ ms, 10x worse than any loot chunk. Plan A first.
- Per-container cost is more likely than first-time cost, but I can't rule out first-time cost for a heavy container type. Still needs `ItemPickerJava` timed per call.

## Capture v4 (profiler 0.4, new area, 610 s)

Different road from v2/v3 (chunks x 1325-1376, y 1186-1369), 6,352 chunks, 8,023 frames, no dropped records, no incomplete scopes. Median frame 18.7 ms, p99 52 ms, 600 frames over 33.3 ms, 9 over 100 ms.

The excess over 33.3 ms, by cause:

| Cause | Frames | Excess | Share |
|---|---:|---:|---:|
| Animals: `IsoAnimal` → `AnimationSet.Load()` | 5 | 2,175 ms | 27% |
| Loot: `loadGridSquareIfNeeded()` | 28 | 860 ms | 11% |
| Other chunk sites (vehicles, animal zones) | 8 | 215 ms | 3% |
| No chunk site above 50% of the frame | 559 | 4,891 ms | 60% |

The last row is mostly ordinary slow frames (p95 is 36 ms), not examined. One exception: 592 ms at 381 s, 14 km/h, 583 ms in game logic and no chunk work. Unexplained.

### Animals: not one stall, five

| Time | Chunk | Stall | Where |
|---|---|---:|---|
| 27.7 s | (1342, 1195) | 278 ms | `addRatsAfterLoading` |
| 423.5 s | (1362, 1239) | 373 ms | `AddRanchAnimals` |
| 578.8 s | (1345, 1295) | 284 ms | `addRatsAfterLoading` |
| 588.8 s | (1348, 1312) | 813 ms | `addChunkToWorld` |
| 598.0 s | (1348, 1344) | 500 ms | `addChunkToWorld` |

All five go through `IsoAnimal.init` → `AnimationSet.GetAnimationSet` → `AnimationSet.Load`. Two samples are in `ZomboidFileSystem.resolveAllDirectories` (walking the game and mod folders with `File.isDirectory`), the others in XML parsing. So the stall is not only XML. `animals.py` says 5 loads and 38 constructors in the whole run, 650.7 ms of XML.

Preloading has to cover rats, ranch animals and the population manager, not only `addChunkToWorld()`. Hook `AnimationSet.GetAnimationSet` or `IsoAnimal.init`. The 813 ms frame also shows 970 ms in the GC counter (the others show 0), so part of it may be GC. Unchecked.

### Loot: cost follows table size

`fillContainer` is 96% of `loadGridSquareIfNeeded()` (4,958 of 5,171 ms), so that site is almost only loot. 5,069 fills in 923 chunks.

| Container | Fills | Median | Max | `getActualSpawnChance` calls per fill |
|---|---:|---:|---:|---:|
| dumpster | 28 | 18.5 ms | 52.2 ms | ~12,600 |
| bin | 250 | 3.0 ms | 32.8 ms | ~4,500 |
| wardrobe | 312 | 1.4 ms | 6.0 ms | ~800 |
| dresser | 411 | 1.0 ms | 6.0 ms | ~590 |
| shelves | 507 | 0.5 ms | 2.4 ms | ~320 |
| counter | 1,301 | 0.2 ms | 4.3 ms | ~120 |

- Fill time follows the number of `getActualSpawnChance` calls (correlation 0.976 over 1,480 fills in the first part of the run). It is a per-candidate loop over the distribution table, and each candidate does `getLootModifier`, `getLootType` and about 4 `ScriptManager.FindItem` (2.5M chance calls, 10M `FindItem` in the run).
- Not first-time cost: the slowest fills are #11 to #104 of their container type, and the first call of every type happened before driving.
- A chunk with 8 containers (2 dumpsters) took 139 ms. So loot hitches reach 50-140 ms in dumpster-heavy places, higher than v2's 23-51 ms. Median chunk is small.
- Timers on `type`, `mod`, `chance` and `find` run in tight loops and inflate their times (about 2 µs per candidate with the nested timers). Trust call counts and proportions, not those microseconds.

Because the same lookups (item name → `Item` → loot type → modifier) repeat for every candidate, caching them looks like a cheaper fix than deferring loot. I have not read the decompiled `ItemPickerJava`, so the cache is a guess until I check that the results do not change at runtime (sandbox settings, Lua).

### What `ItemPickerJava` does per candidate (read from the bytecode)

No decompiler here, so this is `javap -c` of `projectzomboid.jar` (B42.23.0). `doRollItemInternal` loops rolls × entries of the distribution table. For every candidate:

1. `ScriptManager.FindItem(name)` (and a second `FindItem` if the name ends with `Empty`), `containsComponent`, `Rand.Next`.
2. `getActualSpawnChance(...)`:
   - `FindItem(name)` again.
   - `getLootModifier(name)`: `FindItem` a third time, `SandboxOptions.lootItemRemovalListContains` once or twice (HashSet lookup plus a `getItemName` string op), `getLootType(item)` (about 20 `Item` checks and `Objects.equals` calls) and `getLootModifierFromType` (up to ~20 `Objects.equals` against string literals before it returns a static float).
   - `getBaseChance(...)`: a fourth `FindItem`, then `getBaseChanceMultiplier`.
   - `getCurrentLootMultiplier(square)` → `getCurrentDiminishedLootPercentage(square)`. Same value for every candidate of the same container.
3. `FindItem(name, bool)` itself: `String.contains(".")`, then two hash lookups for full names, or `getModule` + `getItemName` + `ScriptModule.getItem`, and a scan of all modules if not found.

That matches the profile: 4 `FindItem` per `getActualSpawnChance` call.

None of it depends on the container or the player, except the last multiplier. `FindItem(name)`, `getLootType(item)` and `getLootModifier(name)` are functions of the item name and the sandbox settings, and they never call `Rand`. Caching them keeps the random sequence, so the generated loot stays identical.

What a cache must respect:

- Invalidate when scripts reload, when the sandbox options change (loot removal list, the static `*LootModifier` floats set by `doSandboxSettings`) and when the distributions are parsed again.
- Do not cache a `null` from `FindItem`: items can appear later (mods, Lua).
- `getCurrentLootMultiplier(square)` can be computed once per fill. I haven't read `getCurrentDiminishedLootPercentage`, so leave it alone until I do.

ZombieBuddy (`@Patch.OnEnter(skipOn)` and `@Patch.Return`) can skip the original method and set the return value, so patching `getLootModifier(String)`, `getLootType(Item)` and `ScriptManager.FindItem(String)` is possible without touching the jar.

Expected gain is uncertain. The timers in v4 inflate `find`, `type`, `mod` and `chance`, so I can't turn their shares into a speed-up. Measure with the loot timers off (stage timings only) before and after.

## The mod (animals)

Java mod for ZombieBuddy, source in `src/smoothdriving`, built with `python build.py` into `SmoothDriving/42/media/java/client/SmoothDriving.jar`. Copy the `SmoothDriving` folder to `Zomboid/mods`, enable it, and approve the local Java mod prompt.

After `GameLoadingState.exit()` it preloads, for every `animset` in `AnimalDefinitions` plus `cow` (the default):

- `AnimationSet.GetAnimationSet(name, false)`, also for `mannequin`.
- `ActionGroup.getActionGroup(name)`.

The console prints `[SmoothDriving] preloaded N animation sets and M action groups [...] in X ms`. X is the startup cost to compare with the 174-813 ms stalls. `Zomboid/SmoothDriving/config.txt` (created on first run) has `animals=true`. Set it to `false` to compare with and without the mod on the same drive.

## Capture v5 (animal preload, 541 s)

Another route (chunks x 671-1418, y 1183-1791), 29,230 chunks, no dropped records. Same profiler as v4. The preload of 20 animation sets took 2,370 ms at startup.

**`AnimationSet.Load()` stalls are gone, but the same pattern came back one level up.** `animals.py`: 183 animals built, 0 `AnimationSet` loads. Three new stalls, all the first call of another cache, `ActionGroup.getActionGroup(animset)` (`ActionState.parse` reads XML):

| Time | Chunk | Frame | Where |
|---|---|---:|---|
| 14.8 s | (1151, 1764) | 300 ms | `addChunkToWorld` |
| 30.4 s | (1087, 1764) | 498 ms | `addChunkToWorld` |
| 465.9 s | (695, 1221) | 174 ms | `addRatsAfterLoading` |

They are 25% of the excess over 33.3 ms (3 of 292 frames, 872 of 3,529 ms). Same cause in the previous capture: `AddCorpses` → `IsoAnimal.initType` → `ActionGroup.getActionGroup` took 170 ms. A fourth first-time load, `IsoMannequin.validatePose` → `GetAnimationSet("mannequin")`, took 51 ms.

The mod now also calls `ActionGroup.getActionGroup(name)` for every animal `animset`, and `GetAnimationSet("mannequin")`. Not tested yet: drive a route with animals and check that the three stalls are gone.

Other stalls left: 5 frames of 100-300 ms in render (91-275 ms in `render_us`, almost nothing in logic or chunk) and a 189-201 ms logic stall without chunk work, as in v4. Neither is from the mod.

## Plan

Hook: `IsoChunkMap.updateInternal()` → `IsoChunk.doLoadGridsquare()`

| # | Step | Stutter it targets | Expected improvement | Cost / risk |
|---|---|---|---|---|
| 1 | Preload all animal animation sets at world load (rats, ranch, population), hooking `AnimationSet.GetAnimationSet` | 5 stalls of 278-813 ms in 10 min, 27% of the excess in v4 | **High**: they are the worst frames by 4x or more | Longer startup, measure it. Part of the 813 ms may be GC |
| 2 | Cache `FindItem`, `getLootType` and `getLootModifier` per item name (ZombieBuddy patch, same random sequence) | 28 loot frames, 860 ms excess in v4, 50-140 ms in dumpster areas | **Medium**: removes 4 `FindItem` and two string-compare chains per candidate. Real gain unknown until measured without the loot timers | Invalidate on script reload, sandbox change and distribution parse. Never cache `null` |
| 3 | Loot off while driving, generate on foot within a few chunks | Same chunks as step 2 | **Medium**, only if step 2 is not enough | Chunks may be marked filled and stay empty. Needs my own pending marker. Singleplayer only |
| 4 | Look at the 592 ms logic stall at 381 s and the 970 ms GC counter at 588 s | 1 frame each | **Medium** if it repeats, unknown for now | Needs another capture to see if it reproduces |
| 5 | Vehicle model/shader preload (`BaseVehicle.addToWorld()` waits on the render thread) | 4 chunks, ~35 ms each | **Low** | Touches the render thread. Not worth it for now |
| 6 | `checkAnimalZonesGenerated()` (3 chunks, up to 58 ms, reads `IsoLot` from disk) | | **Low** | Not targeted |


Open:

- Step 1 covers `AnimationSet.Load()`, but `ZomboidFileSystem.resolveAllDirectories` shows up in two samples. Preloading moves it to startup too, so check how much it costs there.
- The 225 ms in the `IsoAnimal` constructors outside `Load` (v3) is still unexplained, probably first-time cost (other XMLs, class loading, JIT).
- Does the game mark a chunk or container as filled when it loads? Read `doLoadGridsquare()`. Decides whether step 3 is possible.