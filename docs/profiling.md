# ELN performance recording

Create an empty file named `logs/eln-profile.on` in the Minecraft instance directory.
Remove it to stop recording. Each side checks once per second while ticking.
In single player both sides share the switch. On a dedicated server use the
server's own logs directory. The switch persists across restarts.

The profiler appends one row per window to `logs/eln-profile-client.csv` and
`logs/eln-profile-server.csv`. Allow a second for the last row before exiting.
Compare 30 seconds each with the machinery running and stopped, keeping the
camera fixed. Repeat with the machinery running outside the camera view.
Exclude windows around pauses, dimension changes and world loading.

* `epochMs` marks the end of the window. Compute FPS or TPS with
  `samples * 1e9 / elapsedNs`. The median, 95th percentile and maximum
  describe the intervals between frame or tick starts, including waits.
* Timer pairs report call counts and cumulative wall time in nanoseconds.
  Divide by samples and 1e6 for milliseconds per frame or tick. Timers overlap.
  Render and tick timers span Forge START to END events. GPU time requires
  external measurement. Timing and local CSV writes add some overhead.
* Client metrics cover node refresh, transparent node rendering, its shaft
  subset and changes to Minecraft's global chunk update counter during rendering.
  Chunk updates can originate from any mod or the base game.
* Server metrics cover simulation, electrical steps, Thévenin probes by
  generator, motor and one-way DC converter, and calls to SubSystem.solve.
  Shaft writes count speed assignments. Publish targets count elements marked
  for synchronization by speed changes. Packets count NodeBase sends to players.
  Light counters cover metadata changes and removals in LightBlockEntity.

## Per-type rendering costs

`logs/eln-profile-blocks.csv` shares the client file's `epochMs` window key.
Each row covers one rendered type in that window. Group by `family` and
`id` within a session. Transparent and six-sided nodes use descriptor IDs.
Shade blocks use the Minecraft block ID. The name and renderer class help
identify variants that share rendering code.

* Divide `totalNs` by `frames` and 1e6 for milliseconds per frame.
  Across windows, divide summed time by the total frames from the matching
  client windows, including windows where that type was absent.
* Divide `totalNs` by `calls` for average nanoseconds per draw. `maxCallNs`
  is the slowest individual call. A six-sided node counts each rendered
  element separately. Multiple render passes can draw a block more than once.
* Measurements include time spent waiting inside draw calls. They exclude
  static chunk geometry, inventory rendering and separate overlay passes.
  The transparent rows already contribute to the client transparent timer.
