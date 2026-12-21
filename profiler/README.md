# SmoothDrive Profiler 0.4

Test target: Project Zomboid 42.23.0, single player, ZombieBuddy 2.3.4. This diagnostic mod records timing data. It does not change chunk scheduling. Use a separate test world.

Copy the SmoothDriveProfiler folder into your Zomboid mods directory, enable the mod, and review the local Java mod prompt. Look for `[SmoothDrive] doLoadGridsquare call sites: 139` in console.txt on this build. The mod uses the instrumentation instance and ASM library supplied by this version of ZombieBuddy. Other versions may be incompatible. Restart after disabling the profiler to remove its in-memory instrumentation.

## Capture

Drive through the area where the game stutters. Wait two seconds after stopping, then exit normally. The profiler records frames when the game's isDriving() returns true. This can exclude stopped vehicles. Files are local under `%USERPROFILE%\Zomboid\SmoothDriveProfiler`.

- `drive-<id>.csv` records game-thread frame intervals and inclusive timings in microseconds. Frame IDs can have gaps. The first interval in each trip is -1. GC is a change in JVM counters in milliseconds.
- `stages-<id>.csv` records completed direct calls inside IsoChunk.doLoadGridsquare on the game thread. Join by frame and group by frame + chunk_index. wx and wy are chunk coordinates. Each site has a call count, cumulative and longest individual duration in nanoseconds. The site number distinguishes repeated locations in the method and can change across builds.
- The final row per chunk (site -1) contains the remaining time in loops, branches, field accesses, measurement overhead and calls that threw. Incomplete counts are tracked separately. The last column may contain one sampled stack for a chunk taking over 20 ms. A sample is a clue, not proof of how the entire time was spent.
- Durations include blocking, scheduling delays and pauses. Avoid adding nested measurements together. Profiling can itself slow down the game, especially inside tight loops. Compare captures with the same settings.

## Analysis

Run `python stages.py` to inspect the latest capture or pass the path to a stages CSV. Keep its paired drive CSV in the same folder. Run `python analisar.py <drive-file>` for frame statistics. Check dropped records and paired chunk counts before interpreting results.

## Animal timings in 0.3

Run `python animals.py` or pass the path to an animals CSV. Keep drive, stages and animals CSVs from the same session together. The script checks frame and chunk IDs, coordinates, totals, incomplete scopes and dropped records. It reports the whole sample and the target chunk (960, 1024).

The animals file covers synchronous work inside AnimalPopulationManager.addChunkToWorld on the game thread. Four mutually exclusive times add up to population_ns.

- constructor_only_ns covers IsoAnimal construction, including superclass initialization but excluding AnimationSet.Load. Chained constructors count once.
- load_in_ctor_ns covers AnimationSet.Load during construction.
- load_outside_ctor_ns covers AnimationSet.Load elsewhere within the population call.
- other_ns is time outside these scopes.

xml_in_load_ns measures PZXmlUtil.parseXmlInternal inside Load. This includes XML processing, not just file I/O. It is already part of the animation time. Timings include waits and profiler overhead. Counts are outermost calls, not unique animals or distinct files. Check console.txt for all five constructor hooks and the Load and parseXmlInternal hooks before interpreting zero values.

## Loot timings in 0.4

Run `python loot.py` or pass the path to a loot CSV. Keep drive, stages and loot CSVs from the same session together. Look for these lines in console.txt before interpreting results:

- `zombie/inventory/ItemPickerJava loot hooks fill=1 roll=1 proc=1 add=1 cont=2 type=1 mod=2 chance=1`
- `zombie/scripting/ScriptManager loot hooks ... find=2`
- `zombie/LoadGridsquarePerformanceWorkaround$ItemPicker loot hooks ... check=1`

Any other count means the build changed. Zero means that scope is not measured.

`loot-<id>.csv` has one `fill` row per `ItemPickerJava.fillContainer` call made inside a profiled `doLoadGridsquare`, and one `chunk` row per chunk. Join by frame and chunk_index.

- `seq` counts every fill in the session, including the ones before driving and outside any chunk. `type_seq` is the same count for the container type. A first call for a type with a much larger duration than the next ones means first-time cost. A duration that follows the number of items or containers means per-container cost.
- `items` is the item count in the container after the fill. `-1` means it could not be read.
- `total_ns` of a fill row is the whole `fillContainer` call. The `roll`, `proc`, `add`, `cont`, `type`, `mod`, `chance` and `find` columns are inclusive time and outermost call counts of `rollItemInternal`, `rollProceduralItemInternal`, `tryAddItemToContainer`, `rollContainerItemInternal`, `getLootType`, `getLootModifier`, `getActualSpawnChance` and `ScriptManager.FindItem`, counted only inside that fill. They overlap. Do not add them.
- `nested` counts fills started inside another fill. Only the outermost is written.
- The `chunk` row has `calls` and `total_ns` for `ItemPicker.checkObject`, which wraps the fill and the checks around it. Compare with `loadGridSquareIfNeeded` in the stages file to see how much of that site is loot.
- Only fills on the game thread inside a profiled chunk get a row. Frames are recorded when `isDriving()` is true, as before.
- `find`, `type`, `mod` and `chance` run in tight loops, so the timers themselves add overhead. Compare captures with the same settings, and expect fill times a bit higher than without the profiler.

## Lua event handlers in 0.5

`Event.trigger` is instrumented around each Lua callback. `lua-<start-ms>.csv` is rewritten every 10 s and at exit, one row per event and handler: `event,file,function,calls,total_ns,max_ns,slow_calls` (slow = 2 ms or more). Run `python lua.py lua-<id>.csv` to group `LoadGridsquare` by mod. The file shows the workshop id and mod folder, so you can map it to the mod. Times include any nested Lua events the handler fires. Expect a small overhead on every Lua event, since each callback adds two `nanoTime` calls and a map lookup.

## Build from source

With JDK 25 and both local JARs on the classpath, run from this folder in PowerShell. Use a fresh output folder. The game and ZombieBuddy are not redistributed.

```powershell
$game = 'C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid'
javac -proc:none -cp "$game\ZombieBuddy.jar;$game\projectzomboid.jar" -d classes (Get-ChildItem src/*.java).FullName
jar cf SmoothDriveProfiler/42/media/java/client/SmoothDriveProfiler.jar -C classes smoothdrive
```


