# PROJECT KNOWLEDGE BASE
**Project:** android_packages_apps_GameSpace
**Seeded-at-ref:** crdroid/16.0
**Seeded-at-oid:** 271ea90d4edc5bb1bc9387af102d7659c7b213a0
**Seeded-at-date:** 2026-08-14
**Generated-policy-sha256:** 831fceec497e89cad3d18f57f71d7d9fbc2bf2498062efbc079821f326bd17f0

## UPSTREAM DISTILLATION

### Scope and ownership

GameSpace is crDroid's privileged game library, per-game settings UI, session service, and in-game sidebar. It presents and requests game policy; it must not become a second writer for display timing, charging, thermal, network association, haptics, or hardware input state. Those effects belong behind typed owner services with readable requested/effective state and lifecycle restoration.

All path guidance below is `CURRENT_PATH` truth at the seeded OID, which is also this carrier's delivery parent. There are no seed-only path or command claims in this guide.

### Build graph and application map

- `app/src/main/Android.bp` is the platform build entry; `app/src/main/AndroidManifest.xml` declares privileged components and permissions. Keep Soong and manifest changes paired.
- `app/src/main/java/io/chaldeaprjkt/gamespace/GameSpace.kt` is the application root. Boot restoration begins in `BootCompletedReceiver.kt`.
- `app/src/main/java/io/chaldeaprjkt/gamespace/data/` owns persisted app configuration, game identity, optimization requests, session state, and system-setting access.
- `app/src/main/java/io/chaldeaprjkt/gamespace/gamebar/` owns the overlay/sidebar presentation. `GameSpaceService.kt` and `SessionService.kt` coordinate lifecycle; cards and scenes remain UI clients.
- `app/src/main/java/io/chaldeaprjkt/gamespace/gamebar/brightness/` and `app/src/main/java/io/chaldeaprjkt/gamespace/gamebar/fps/` are focused presentation/interactor boundaries. They should consume owner APIs rather than infer support from settings or properties.
- `app/src/main/java/io/chaldeaprjkt/gamespace/gamebar/mapper/` owns touch-mapping UI and injection coordination. Preserve exactly-once input handling and teardown when a session or overlay ends.
- `app/src/main/java/io/chaldeaprjkt/gamespace/settings/`, `app/src/main/java/io/chaldeaprjkt/gamespace/preferences/`, and `app/src/main/java/io/chaldeaprjkt/gamespace/ui/viewmodel/` separate settings presentation, custom preference storage, and UI state.
- `app/src/main/res/` contains layouts, preferences, overlays, strings, and drawables. Translation-only changes stay separate from functional changes.

### Interfaces, policy, and extension boundaries

This app defines no HAL and carries no sepolicy source. New privileged capabilities require a typed framework/Lineage/crDroid service contract, package permission and policy integration in the owning projects, fake-backed tests, and truthful support reporting. Do not expose raw panel IDs, sysfs nodes, vendor performance IDs, or shell commands to the app.

Sessions should be declarative: GameSpace names the profile and correlation/session generation; each hardware owner converges its own state. Client, service, game, user, or backend death must clear or advance desired state without imperative cross-service rollback chains.

### Verification and conventions

The codebase is Kotlin-first with a small Java preference layer. Follow existing coroutines/Flow and dependency-injection patterns; subscribe before triggering asynchronous behavior and use bounded timeouts only as deadlock backstops. Test state reducers, lifecycle cleanup, unsupported capabilities, and duplicate session events without fixed sleeps.

Functional subjects use `GameSpace: <imperative description>`; Crowdin translation commits are separate. Keep resource names and preference keys stable unless migration is included.

## OUR DELTAS

- `379dc87ebaa988884e3c2f4491bf1c02682d1280` consumes the Lineage semantic performance-policy contract from lineage-sdk `8439d2cc`: GameSpace subscribes before requesting a generation/correlation-bound lease, gates profile controls on readable+writable+restorable access, renders owner requested/effective/reason events, and rejects unknown persisted profiles without becoming a hardware writer.
