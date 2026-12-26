# ELN advanced profiling

Create an empty file named `logs/eln-profile-advanced.on` in the game directory.
Remove it after the measurement. Each side checks once per second. The separate
`eln-profile.on` marker can keep basic recording enabled. Logs append until disabled.
For a dedicated server, enable recording separately in its working directory.

Run `python script/eln_profile.py "path/to/logs" --seconds 30` from the checkout.
The report uses the last available windows per side, even after recording stops.
Keep camera, resolution, frame cap and shader settings stable during comparisons.
Compare against basic mode to estimate instrumentation overhead.

Advanced CSV rows share epochMs with the basic CSV. Each metric records count,
sum and maximum within a window. Time units are indicated by suffix. Node class
names represent client refresh time in nanoseconds. Normalise phase sums by
samples for cost per frame or server tick. Timings overlap. In particular MNA
is part of electrical time and shader updates are part of refresh.

- threadCpuNs measures the current thread over the window when supported.
  jvmGcMs and heapBytes are JVM-wide. Do not sum them across sides.
- gpuRenderSpanNs measures OpenGL timestamps around RenderTick START to END.
  Includes other mods and idle gaps. Results arrive in later windows, and
  pending queries are discarded on stop. Requires OpenGL 3.3.
- Block draw time includes driver waits. The shadow split depends on a known
  shader flag. modelLists counts instrumented Obj3D, StaticGeometry and
  composite list submissions, including calls during compilation. It is not
  a count of physical GPU draw calls.
- sectionDraws counts submitted section lists. sectionRebuilds counts rebuilds
  due to placement, state, lighting or cache changes. Compare these per frame.
  Block calls still include requests served by an earlier submission in the
  same frame. Six-node timing includes local transforms in this build.
- Visibility checks include LED light selection as well as tile render attempts.
  tubeUpdateNs includes early returns. tubeParts and tubeLines count inputs and
  merged lines on actual shader updates.
- p99Ns and threshold counts refer to consecutive start intervals. Server ticks
  normally occur about 50 ms apart. A long interval alone does not prove overload.
