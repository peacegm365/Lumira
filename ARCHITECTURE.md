# Architecture and dependency map

## Runtime layers

```mermaid
flowchart TB
  Activity[MainActivity / composition root]
  OOBE[First-run OOBE]
  Presentation[app/presentation + app/ui]
  Domain[core/domain\nmodels + ports]
  Data[core/data\nAndroid adapters]
  Rust[native/src\nweb protocol + signing + JNI]
  Miuix[Miuix UI + Glass]
  Media3[Media3 / ExoPlayer]
  Coil[Coil]

  Activity --> OOBE
  Activity --> Presentation
  Presentation --> Domain
  Activity --> Data
  Data --> Domain
  Data --> Rust
  Presentation --> Miuix
  Presentation --> Media3
  Presentation --> Coil
```

- `:app` owns the Activity, OOBE, Compose navigation, feature state and UI. `MainActivity` is the composition root: after OOBE it creates the production adapters and injects the domain ports through `QingyingViewModelFactory`.
- `:core:domain` contains app models and narrow ports (`NativeCommandPort`, `MediaRepository`, `AuthorPageRepository`, `Diagnostics`). It has no Android, Compose, Miuix, Media3 or Rust dependency.
- `:core:data` implements those ports with Android storage, the JNI `NativeCore`, the encrypted session file, Media3 cache/player, MediaStore downloads and local author-page cache. Its `preBuild` owns the Rust ARM64 build task.
- `native/src` owns the web-only request protocol, signing and Rust-side normalization. Kotlin presentation code no longer loads or calls JNI directly.

The native request contract remains a command plus JSON payload because the Rust protocol already has many feature routes. The transport/session implementation is behind `NativeCommandPort`; replacing that wire contract is a separate migration.

## Dependency versions

`gradle/libs.versions.toml` is the single version source for Gradle plugins and Android libraries. All four Miuix artifacts (`miuix-ui-android`, symbol icons, Glass and navigation) share `0.9.5-rc06`; do not update one artifact independently. The app uses Miuix basic primitives for typography, scaffolds, scrolling and text entry, and Miuix Glass surfaces for navigation, cards, dialogs, sheets, action rows, toggles and sliders. Compose Foundation remains responsible for layout, gestures and pagers; WebView and Media3 PlayerView remain platform-specific content surfaces.

## First-run OOBE

`MainActivity` checks the private `onboarding/completed` preference before creating `QingyingViewModel` or the network/media adapters. The OOBE is a three-step first-run flow built from the installed Miuix Glass components; completion is persisted before the main feed is composed. The current Miuix artifacts do not provide a dedicated OOBE screen, so the flow composes the official Glass building blocks instead of introducing another UI library.

## Build graph

```text
:app:testDebugUnitTest
:app:assembleDebug
  └─ :core:data:preBuild
       └─ cargo ndk build --release --locked (arm64-v8a)
```
