# Agents

If you learn things about making the Gradle build work in the sandbox, document it under the Sandbox section.

# Various Notes

* This is a Minecraft Forge 1.7.10 mod called Electrical Age (Eln). It uses an updated GTNH Gradle build system.
* We are aiming to move to 100% Kotlin. Where possible, use Kotlin for new code.
* Java source files belong in the `src/main/java` directory. Kotlin source files belong in the `src/main/kotlin` directory.
* Do not update the Gradle configuration or wrapper without asking first. They are from an upstream repository.
* If you create documentation, please add it do the `docs` directory.
* Do not move the `id` or `subId` of existing registered items or blocks unless explicitly asked. Those values are world-save sensitive and changing unrelated ones breaks existing saves.
* **i18n (internationalization) workflow**:
  - Wrap all user-facing strings with `tr()` and item/block names with `TR_NAME()`.
  - Avoid dynamically constructing strings; keep them as complete phrases so translators can work with them.
  - Use positional parameters (`%1$`, `%2$`, …) for runtime values instead of string concatenation or direct variable embedding — this allows translators to reorder arguments for their language.
  - After adding new items or translatable strings, run `./gradlew generateLangFiles` to update the language files. Do not manually edit language files unless fixing an existing translation.
* The javac deprecation/unchecked warnings reported from `build/rfg/minecraft-src/java` were already investigated. They come from generated/decompiled patched Minecraft/Forge sources, not Electrical Age source. Running `compilePatchedMcJava` with `-Xlint:deprecation` and `-Xlint:unchecked` shows details such as deprecated Forge progress APIs and raw collection usage in Minecraft classes. There is not a meaningful durable fix in this repository because `build/rfg/minecraft-src` is generated from an external source; suppress, isolate, or leave diagnostic lint opt-in rather than trying to patch those generated files.

# Sandbox

* With a running Gradle Minecraft client on Windows, the sandboxed build timed out on `.gradle/caches/journal-1/journal-1.lock`. An offline build outside the sandbox with `--project-cache-dir .gradle/pv-project-cache` and the same local Gradle home allowed both processes to run without stopping the client or deleting locks.

* If Gradle's Git version lookup fails with "dubious ownership", setting `$env:VERSION="0.0.0-local"` for the local test process bypasses Git version inference without changing Git trust settings. A fresh offline build with `--no-daemon --no-configuration-cache` worked with the populated project-local cache.

* The GTNH settings plugin requires Java 25 to launch Gradle. In PowerShell, for in-process Kotlin compilation, pass `"-Pkotlin.compiler.execution.strategy=in-process" "-Dorg.gradle.jvmargs=-Xmx2048m"` to the wrapper. The default 512 MiB heap can cause Gradle to stop due to garbage collector thrashing. These flags apply only to that invocation.

* On Windows, if Kotlin reports "No class roots are found in the JDK path" even though the local JDK 8 contains `jre/lib/rt.jar`, a fresh `--no-daemon --offline` test build outside the sandbox worked with the same project-local Gradle home. No wrapper or toolchain change was needed.

* With a project-local Gradle home, CoFHCore may fail during `runClient` with "Failed to select mappings directory". Set `mappingDir=../../.gradle/caches/minecraft/de/oceanlabs/mcp/mcp_stable/12` in `run/client/config/CodeChickenLib.cfg` after the build generates joined.srg, methods.csv and fields.csv.

* On Windows, if Temurin reports `PKIX path building failed` while downloading Gradle and Windows already trusts the connection, set `$env:JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStoreType=Windows-ROOT -Djavax.net.ssl.trustStore=NONE"` for the build process. This keeps certificate validation enabled.

* When `./gradlew` fails inside the sandbox claiming it “Could not determine a usable wildcard IP”, rerun with `GRADLE_USER_HOME=$PWD/.gradle` and, if needed, request escalation—the build otherwise succeeds once it can write its cache and bind to an IP.

* If compileTestKotlin reports unresolved references to existing top-level functions across unrelated packages after an incremental build, retry the offline build with "-Pkotlin.incremental=false" and --no-daemon. Quoting the entire property in PowerShell keeps the dot from splitting the argument. This restored test compilation without changing the Gradle configuration.

* If compileJava hangs after Windows reports "could not open (5) pipe" for javatool, stop the stalled build to release the Gradle lock. Repeating the same offline --no-daemon build outside the sandbox allowed Jabel to initialize and the tests to run.

* Keep edited Kotlin files in LF format as specified by .gitattributes. On Windows, generateLangFiles silently missed nested TR_NAME calls in CRLF files and removed existing translations. Restoring LF before regeneration preserved the original keys.

* If Jabel stalls on a Windows javatool pipe error, preloading the cached Byte Buddy agent in JAVA_TOOL_OPTIONS for this build process (for example -javaagent:<absolute path to byte-buddy-agent-1.14.9.jar>) allowed compileJava to initialize in the sandbox. Do not change the wrapper or global Java settings.
