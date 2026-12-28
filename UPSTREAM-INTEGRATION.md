# Android architecture integration

This branch stages the full Android/Tauri codebase supplied as `jarvis-main.zip`
without replacing the existing web preview or Android shell.

## Pinned source

- Upstream: https://github.com/AnaaySampat/jarvis
- Pinned commit: `cab26895f3e9f5824172dd39af5f42512f84e3ea`
- Local path: `upstream/jarvis`
- License: MIT. The upstream LICENSE and attribution remain inside the submodule.

The submodule is pinned to a commit rather than tracking a moving branch, so builds
are reproducible. Update it only after reviewing the upstream diff and its security
notes.

## What is kept separate

- The current prototype remains at the repository root (`index.html`) and continues
  to be the GitHub Pages preview.
- The existing Android WebView shell remains under `android/`.
- The full Tauri/React/TypeScript/Rust/Kotlin app is available under
  `upstream/jarvis/jarvis-studio-gui/`.

No app identifier, display name, live website, or release channel is changed by this
staging step.

## First build

Clone with submodules:

```sh
git clone --recurse-submodules https://github.com/assistingmikey/AI-Assistant-.git
cd AI-Assistant-/upstream/jarvis/jarvis-studio-gui
npm ci
npm run typecheck
npm test
npx tauri android build --debug --apk --target aarch64
```

The `Build upstream Tauri Android APK` workflow performs a clean CI debug build
from the pinned submodule. Its APK is a validation artifact only, not a release.

## Integration sequence

1. Build the pinned upstream app in CI and resolve any environment/build failures.
2. Compare the current prototype's work (permissions screen, Instagram exact-row
   chat preparation, attachments and UI) against the upstream app, feature by feature.
3. Port only missing, tested behavior into the Tauri React/Kotlin architecture. Do not
   keep two competing Android shells in the eventual release.
4. Close the documented native-approval and tool-risk gaps before enabling broad
   phone automation.
5. Test on a physical Android device, then decide whether to replace the prototype
   preview and prepare a release.

## Known limits

The source archive documents open security findings and many device checks that have
not been run. A successful compile is not proof of safe or reliable phone automation.
The local build environment used for this staging check did not have Rust/Cargo,
Gradle, or Android build tools; CI is the next build gate.
