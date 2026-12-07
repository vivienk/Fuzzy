# Fuzzy handoff

This repository is the handoff source for the Fuzzy PICO Spatial app and its companion Vercel web service.

## Current state

- Android/PICO package: `com.fuzzy.christmas`
- Current native app version: `0.3.52` (version code `57`)
- Git branch: `fix/pico-world-lifecycle`
- The receiver flow starts with the Santa gift and reveals North Pole after it is opened.
- The Creator flow enters a blank chosen world directly.
- The native app includes: receiver gifts, fish and moose interactions, music controller, liquid-glass panels, generated Tripo gifts, and the light-brown holly letter asset at `app/src/main/res/drawable/letter_holly_brown.png`.

## Build and headset installation

Prerequisites: Node.js 20+, Android SDK API 35, JDK 17 or 21, PICO CLI, and a PICO headset with USB debugging accepted.

```sh
./gradlew assembleDebug
pico-cli app install app/build/outputs/apk/debug/app-debug.apk -r
```

Open Fuzzy manually in the headset after installation. Avoid launching it separately with the CLI, which can leave duplicate spatial windows alive.

Useful device commands:

```sh
pico-cli device list
pico-cli capture screenshot --out /private/tmp/fuzzy.png
pico-cli log -b crash -n 200
```

## Services and credentials

- Native Tripo endpoint: `https://fuzzy-preview.vercel.app/api/tripo`
- Vercel project root directory: `prototype/web`
- Vercel environment variables needed for live services: `TRIPO_API_KEY`, `DATABASE_URL`, and Clerk server configuration such as `CLERK_SECRET_KEY`. Keep them in Vercel; never add them to this repository or an APK.
- The card API lives in `prototype/web/api/cards/` and uses Neon through `DATABASE_URL`.
- The Android app does not contain a Tripo API key.

## Project landmarks

- Main native runtime: `app/src/main/java/com/fuzzy/christmas/content/HomeVolume.kt`
- Native Tripo client: `app/src/main/java/com/fuzzy/christmas/network/TripoGiftClient.kt`
- Shared web/Vercel proxy: `prototype/web/api/tripo.js`
- Card API/auth helpers: `prototype/web/api/_fuzzy.js`, `prototype/web/api/cards/`
- Scene bake pipeline: `scripts/bake-native-scenes.mjs`
- Infrastructure history: `docs/Fuzzy-Infrastructure-Report.md`

## Known cautions

- Physical-headset validation remains essential for hand pinch, animation lifecycle, and object collision behavior.
- The app intentionally keeps receiver and Creator flows distinct; avoid reintroducing a wrapped-entry gift in Creator mode.
- Generated models are downloaded to the Android app cache; durable cloud delivery is implemented separately by the web card API and still needs end-to-end product validation.
- `.pico-cache/`, `.vercel/`, and `.env*` are local-only and intentionally excluded from Git.
