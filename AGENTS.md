<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:start -->
## Plugin Context

### Spatial Accessibility Runtime Fast Path

For gameplay or a business goal, load the `spatial-accessibility` Skill directly.
Reject requests requiring real-time reactions before code, device queries or dispatch.
Unknown scenes fail closed. A supplied source-proven static initial state uses one goal
call without an extra setup query; cosmetic NPC movement alone does not reject the task.

For a clear single action, when project instructions already declare the CLI entry, device,
package, target and action arguments, use this fast path:
- execute exactly one declared `interact act` command, one `interact route` command for a
  Contract-declared cross-surface target, or one `interact batch` command for multiple
  ordered actions;
- do not read additional plugin context, invoke a Skill, inspect source, query first, call
  `--help`, or repeat a performed mutation;
- use `--action <string-key>` and `--arguments '<json-object>'`; never use `--args`,
  `--key`, or put JSON after `--action`;
- append `--refresh never --compact --format json` for local transform actions;
- return dispatch results separately from application goal completion; `performed` is not
  completion evidence.

Exact single-action shape:

```bash
pico-cli interact act --device <serial> --package <package> \
  --semantic-id <semantic-id> --action <string-key> \
  --arguments '<json-object>' --refresh never --compact --format json
```

Exact cross-surface shape:

```bash
pico-cli interact route --device <serial> --project <app-project> \
  --component <contract-id> --action <string-key> \
  --arguments '<json-object>' --compact --format json
```

For development, authoring, audit, unknown targets or arguments, ambiguity, or runtime failure, read `./PICO-SPATIAL-AGENTIC-TOOLS.AGENTS.md` for the full PICO Spatial plugin guidance.
<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:end -->

---

## Genesis Lab (创世实验台) Project Guidance

### Project Overview
- **App Name**: Genesis Lab (创世实验台)
- **Package**: `com.genesislab.spatial`
- **Target SDK**: PICO Spatial SDK `6.3.4` (Android `compileSdk=35`, `minSdk=35`, `targetSdk=35`, Kotlin `2.1.20`, AGP `8.13.2`, `arm64-v8a`)
- **Container Architecture**: `DefaultStage` (`stage` template) for unbounded tabletop MR synthesis workbench + evolving micro-world + cosmic sky expansion, paired with SpatialUI multi-window panels (Element Encyclopedia, Synthesis History & Hints, Evolution Graph).

### Hard Engineering Rules
1. **SpatialUI Only**: All 2D UI MUST use SpatialUI (`com.pico.spatial.ui.design.*`, wrapped in `PicoTheme`, using `PicoTheme.colorScheme.*` and `PicoTheme.typography.*`). Material / Material3 (`androidx.compose.material*`) is strictly forbidden.
2. **Build on DevBox, Edit & Debug Locally**:
   - Do NOT run Gradle builds locally on macOS (Android SDK is hosted on `devbox`).
   - Run remote builds via `bash scripts/build-devbox.sh :app:assembleDebug` (or `:app:testDebugUnitTest`).
   - Deploy and debug on local PICO Emulator via `bash scripts/deploy-emulator.sh` or `pico-cli app install/launch/log/capture/scene-inspector`.
3. **ECS Discipline**:
   - Keep per-frame 3D simulation, animations, and attraction/evolution behavior in ECS `System`s, not Compose recomposition loops.
   - Perform one-shot 3D loading in `SpatialView(initial = ...)`, reuse `MeshResource`/`Material` via a scene-lifetime `ResourceRegistry`, and explicitly destroy entities / close resources / cancel subscriptions on teardown.
   - Never use hyphenated entity names (`Entity.setName(...)` rejects `-`; use snake_case like `elem_water_01`).
   - Never register two `detectSpatial*` recognizers in the same `pointerInput` block.
   - All Entity/Component/Animation mutations must run on `@MainThread`.
4. **Asset Packaging**:
   - Keep `.usdz`, `.glb`, `.bundle`, `.wav`, `.ogg` uncompressed in `androidResources.noCompress`.
5. **Architecture & Docs**:
   - See `docs/DESIGN.md` for full product, spatial interaction, element graph, and milestone design.

