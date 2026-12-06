# Fuzzy infrastructure report

**Scope:** current native PICO app at `work/Fuzzy-latest`, version **0.3.52** (version code 57). This report distinguishes repository evidence from live headset observation.

## 1. Executive summary

Fuzzy is a native Android/PICO Spatial app for receiving and creating small 3D Christmas cards. A receiver begins with a wrapped gift, then enters one of three miniature worlds: North Pole Village, Wizardry Magic Christmas, or Funky Candy Land. A creator can select a world, write a note, choose music, reveal/add objects, and request an AI-generated 3D gift.

It is not a WebView: the Android app uses Kotlin, Jetpack Compose-style PICO spatial UI, PICO entities, GLB assets, and a volumetric window. The repository also contains a separate browser prototype and asset-authoring tools; these are useful references, but do **not** prove that a browser behavior exists in the headset APK.

## 2. Architecture

```mermaid
flowchart LR
    H[PICO headset / OS 6] --> A[LaunchActivity]
    A --> S[SpatialApplication]
    S --> M[mainApp + DefaultWindowContainer]
    M --> V[HomeVolume / WorldVolume]
    V --> E[PICO entities + GLB scenes]
    V --> U[Spatial attachments: panels, buttons, text]
    V --> P[SharedPreferences]
    V --> T[Tripo HTTPS proxy]
    T --> G[Generated GLB in app cache]
    G --> E
    B[Node scene-bake script] --> APK[Bundled assets in APK]
    APK --> E
```

| Layer | Implementation | Responsibility |
|---|---|---|
| App shell | `Main.kt`, `SpatialApplication.kt`, `LaunchActivity.kt` | Registers PICO app and creates its default window container. |
| Main experience | `content/HomeVolume.kt` | World selection, loading, animation, input, UI attachments, persistence calls, music, object interactions. This is the dominant feature file. |
| Model state | `model/GreetingState.kt`, `EditorState.kt`, `EffectFrame.kt` | Receiver/open state, note/decorations, procedural effect frame math. |
| Network | `network/TripoGiftClient.kt` | HTTPS calls to the server-side Tripo proxy and generated GLB download. |
| Native assets | `app/src/main/assets/` and Gradle-generated assets | Islands, entry gift, effects, skies, music, record player. |
| Web prototype | `prototype/web/` | Separate browser version and source assets; not the native runtime. |

The manifest configures a named `FuzzyChristmas` volumetric window: 4000 × 3000 × 2600 dp, fixed scale, gravity aligned, and no material background. Android API 35 and ARM64 are required. The application has Internet permission for Tripo generation.

## 3. Runtime flow

```mermaid
sequenceDiagram
    participant R as Receiver
    participant App as Fuzzy native app
    participant P as PICO Spatial runtime
    participant T as Tripo proxy
    R->>App: Launch
    App->>P: Load GLB world, entry gift, skies, effects
    App->>R: Wrapped gift / opening state
    R->>App: Open gift or automatic fallback
    App->>P: Reveal island, attachments, soundtrack
    R->>App: Open boxes, mailbox, character actions
    R->>App: Create a card
    App->>R: Save-current-card confirmation
    R->>App: Select theme, note, music, gift prompt
    App->>T: Start / poll generation request
    T-->>App: Generated GLB
    App->>P: Load generated GLB into selected gift slot
```

### Receiver mode

1. `HomeVolume` restores the last selected world and starts a fresh receiver `GreetingState`.
2. `loadWorldScene` loads the chosen GLB, gift, sky, effects, record player, interaction markers, variants, and gift anchors.
3. The wrapped gift is shown before the world. The current build includes a short automatic opening fallback because hand-pinch routing has been unreliable on device.
4. Once opened, the world is transformed/scaled inside `sceneRoot`, UI attachments are enabled, and the music panel appears.
5. Mail, object targets, gift boxes, fishing state, and receiver gift reveals are managed in `WorldVolume` state.

### Creator mode

Creator mode is entered after the receiver path. It exposes theme selection, note editing, up to three decorations/gifts, effects/music controls, and the new five-track music choice. It is currently a local-device workflow, not an account-backed or share-link workflow.

## 4. Worlds, assets, and interactions

`WinterWorld` defines the three themes and their transforms:

| Theme | Primary scene | Supplemental assets |
|---|---|---|
| North Pole Village | `north-pole.glb` (generated/bundled) | `village-sky.glb`, village effects JSON/GLB, record player, decorations. |
| Wizardry Magic Christmas | `academy.glb` | `academy-sky.glb`, academy effects JSON/GLB. |
| Funky Candy Land | `candy.glb` | `candy-sky.glb`, candy effects JSON/GLB. |

The main scene loader attaches PICO `Entity` objects, lights the North Pole tree, enlarges selected igloos, adds an island-level collider, and maps named entities to generic `ObjectTarget` actions. Effects are described by JSON and updated procedurally using `effectFrame` for glow, spark, smoke, and steam.

Reusable behavior includes `ObjectTargetSpec`, mailbox attachment placement, generic gift-box states, procedural effects, a shared fishing status pill, and scene transform/rotation. World-specific behavior is mostly derived from asset node names and interaction map entries: moose feeding, ice fishing, owl/post delivery, candy greeter, and Santa cookie actions.

The record player is a baked native GLB, positioned at an authored island anchor. Its record rotation is driven by the in-app clock. UI is represented by `AttachmentPanel` entities rather than baked text meshes.

## 5. Audio

`HomeVolume.kt` creates an Android `MediaPlayer` from a bundled asset and loops it while music is enabled. Creator mode offers five tracks:

1. Toymaker’s Workshop (existing Fuzzy track)
2. Chasing Snowflakes
3. Christmas Jazz
4. It’s Christmas Coming
5. Snowbound Bossa

The chosen asset filename is stored under `music_track` in the world’s local preferences and is restored when that world reopens. Playback starts/stops with the app’s music state; the record model spin uses the same enabled state. The music files add roughly 25 MB of packaged source assets, so APK-size/performance validation should be repeated for release.

## 6. Local data and persistence

There is no cloud database, account identity, cross-device sync, or real recipient transfer. State is stored on the headset using `SharedPreferences`.

| Preference scope/key | Meaning |
|---|---|
| `fuzzy_worlds` / `world` | Last selected `WinterWorld`. |
| `fuzzy_keepsakes_v2` for Village; `fuzzy_keepsakes_<theme>` for other worlds | Theme-specific receiver/creator state. |
| `message` | Note text, capped by `EditorState` at 500 characters. |
| `decorations` | Comma-separated decoration types, maximum three. |
| `mail_read` | Whether the mail alert has been read. |
| `christmas_kept` | Local keep/save marker. |
| `tree_lit` | Tree-light state (currently treated as permanently lit in the UI). |
| `music_track` | Selected audio asset filename. |

Generated Tripo models are downloaded to the app cache and loaded into the active scene. They are not a durable export or a cross-device saved asset. Clearing application data removes all preferences and cached generated models.

## 7. Network and external dependencies

### Tripo

`TripoGiftClient` calls a hard-coded Vercel preview endpoint. It posts a text prompt, polls a task ID, downloads `object` as a GLB, validates a minimal file length, and loads it from the app cache. The APK does not contain a Tripo key; the proxy owns that credential.

Failure points: no network, proxy outage/deployment change, credentials/quotas, malformed response, long generation time, invalid or oversized GLB, and cache eviction. The endpoint should be configuration-driven rather than embedded in application source before release.

### Build dependencies

- Android Gradle Plugin 8.13.2; Kotlin 2.1.20.
- PICO Spatial BOM 6.1.9; the connected device log previously reported Spatial Foundation 6.2.0 alpha runtime components.
- Node is needed for `scripts/bake-native-scenes.mjs`; Gradle invokes it before packaging.
- Android SDK 35 and JDK 11-compatible target configuration are required; project guidance recommends JDK 17 or 21.

## 8. Build, deployment, and testing

The standard debug build is:

```sh
./gradlew testDebugUnitTest assembleDebug
pico-cli app install app/build/outputs/apk/debug/app-debug.apk -r
pico-cli app info com.fuzzy.christmas
```

The launch activity is `.platform.LaunchActivity`, package `com.fuzzy.christmas`. Current tested installation target has been a PICO headset with ID `PB311XHGKC200124G`.

Before package creation, Gradle runs `bakeNativeScenes`, which converts/shared-bakes web-source scene assets into generated native assets. Existing unit tests cover note validation, decoration limit/migration, persistence round-trips, and finite procedural effect values. They do **not** cover hand interaction, depth/layout, real animation rendering, audio playback, or Tripo end-to-end behavior.

Useful diagnosis commands:

```sh
pico-cli device list
pico-cli app info com.fuzzy.christmas
pico-cli log --pid <PID> --lines 0
pico-cli log -b crash -n 200
```

## 9. Verified runtime findings and risks

| Area | Evidence / state | Severity | Recommended next step |
|---|---|---:|---|
| Spatial lifecycle and animation | **Verified on headset log:** PICO can mark the still-visible spatial card as background. Earlier code paused animation/clock in that state. Version 0.3.51 removes that dependency. Post-fix visual confirmation is still needed. | High | Record a 30-second headset capture after opening each world and verify clock/effects and authored animation together. |
| Hand pinch and entry actions | **Reported on headset:** native controls and direct gift taps have repeatedly failed to react. Current build includes a self-opening fallback to avoid a dead-end. | High | Build a minimal isolated PICO interaction test screen; establish one verified input pattern before restoring every world interaction. |
| Input architecture | Raw pointer/drag handling, PICO UI buttons, attachment panels, and colliders are mixed in `HomeVolume.kt`. | High | Split input routing from UI and world state; use a single interaction abstraction with headset tests. |
| Animation assets | Code plays all authored world clips and updates procedural effects. Asset node names and clip availability are export-dependent. | High | Log/inspect clip names per scene and add automated asset manifest checks during baking. |
| Layout/collisions | Several transforms are hard-coded in one large update block. Users have reported panel/gift overlap and object collisions. | High | Replace scattered literals with per-world placement data and run a visual layout checklist for every theme. |
| PICO lifecycle timeout | A headset log showed a pause timeout while the runtime changed entity enabled state during lifecycle transition. | Medium | Avoid heavy entity enable/disable work during lifecycle callbacks; profile the world activation path. |
| Local-only “sharing” | Save is local preferences; it does not create a transferable card or recipient payload. | High | Define a card schema, asset-storage strategy, auth model, and share/deep-link flow before describing it as sending a card. |
| Tripo proxy | Endpoint is a preview Vercel URL hard-coded into the APK. | High | Move to managed production configuration; monitor tasks and add retry/cancellation/timeouts. |
| Music licensing/distribution | Four user-provided files are now bundled; license/usage rights are not represented in code. | Medium | Verify license, attribution, redistribution, and streaming rights before public release. |
| Code organization | `HomeVolume.kt` owns most runtime systems and is very large. | Medium | Extract scene loader, interaction controller, audio controller, persistence repository, and UI panels. |

## 10. Recommended roadmap

| Priority | Work | Complexity |
|---|---|---:|
| 1 | Make a minimal PICO headset interaction test scene; verify controller select and hand pinch before integrating it into Fuzzy. | Medium |
| 2 | Capture and verify each world’s authored clips, procedural effects, and lifecycle behavior on physical hardware. | Medium |
| 3 | Move all placement values into per-world configuration; review panel/gift/character separation visually. | Medium |
| 4 | Split `HomeVolume.kt` by responsibility and add state-machine tests for receiver/creator flow. | Large |
| 5 | Replace local-only “save/share” with a server-backed 3D-card payload and receiver deep link. | Large |
| 6 | Productionize the Tripo proxy and add durable generated-asset storage. | Large |
| 7 | Validate music rights and optimize/compress audio assets. | Small–Medium |

## Current state of the app

**Verified:** debug APKs compile and unit tests pass; PICO headset deployment works; PICO log confirmed the spatial-container lifecycle can report background while visible; version 0.3.51 changes animation handling accordingly; version 0.3.52 includes the five-track music picker in code and was installed.

**Implemented in code but requiring repeat headset confirmation:** receiver unwrapping/reveal, world loading, creator controls, note/mail persistence, music switching, record spin, effects, object target flows, fishing flow, generated gift flow, and animation playback.

**Not implemented as a production capability:** account identity, cloud sync, durable shared cards, recipient link delivery, production-grade Tripo configuration, guaranteed cross-device persistence, and fully validated hand-pinch/direct-object interactions.
