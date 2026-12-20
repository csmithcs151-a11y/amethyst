# F-Droid offline translation: implementation plan

## Status

Design spike only. This document does not claim that offline translation is implemented or that a debug APK can be built yet.

## Goal

Add opt-in, on-device translation to the F-Droid Android flavor without sending note text to a translation service. The first milestone is limited to public Nostr notes. Direct messages, drafts, profile fields, and other private or user-authored content are out of scope.

## Existing integration points

- Shared API: `commonsUI/src/commonMain/kotlin/com/vitorpamplona/amethyst/commons/ui/components/TranslationPlatform.kt`
- Shared result model: `commonsUI/src/commonMain/kotlin/com/vitorpamplona/amethyst/commons/ui/components/TranslationConfig.kt`
- F-Droid platform binding: `amethyst/src/fdroid/java/com/vitorpamplona/amethyst/ui/components/FlavorTranslationPlatform.kt`
- F-Droid service stub: `amethyst/src/fdroid/java/com/vitorpamplona/amethyst/service/lang/LanguageTranslatorService.kt`
- Play implementation is a reference for Amethyst's current language preferences, model-download settings, cache behavior, and translation UI. It must not be reused as an F-Droid dependency because it relies on Google ML Kit.

## Candidate engine

Evaluate the stable Bergamot Translator WebAssembly v0.4.5 release as the first candidate; do not pin the moving "Latest Build". It can run locally in an isolated WebView/worker and does not require a central translation endpoint. Mozilla's current translations project publishes the model registry and says released model files are MPL-2.0; a Mozilla maintainer also confirmed the released model weights use MPL-2.0 in issue #1434. The older firefox-translations-models repository is archived, so use the current Mozilla translations project and its model registry rather than the archived repository. This is still a candidate, not an approved or verified dependency yet.

Before integrating it, pin and independently verify:
- the exact v0.4.5 runtime JavaScript/WASM release assets, immutable source revision, and independently calculated SHA-256 values;
- each selected model registry record, exact artifact URL/revision, MPL-2.0 license evidence, and SHA-256 values;
- compatibility with Amethyst's minimum Android version and supported ABIs;
- F-Droid reproducible-build and source/binary inclusion requirements;
- memory use, cold-start time, cancellation, and behavior on lower-memory devices.

Do not copy implementation code from GPL-3.0 projects into this MIT-licensed repository. Use them only as architectural references.

## Security and privacy requirements

1. Translation runs locally after the user explicitly chooses to download a runtime/model.
2. Show the download size, source, license, and verification status before download.
3. Verify SHA-256 before loading any runtime or model. Reject mismatches and remove the incomplete artifact.
4. Store artifacts in app-private storage; never request broad storage access.
5. Do not send note text, language metadata, account identifiers, or keys to a translation server.
6. Do not load remote scripts or remote executable code into the translation WebView.
7. Restrict the WebView bridge to the minimum typed operations required; disable file/content access and unnecessary WebView capabilities.
8. Keep the original note available and make translation failure a safe no-op.
9. Do not translate decrypted DMs or other private content in this first milestone.
10. Model deletion and cache clearing must work when the user disables the feature or blocks a source language.

## Proposed milestones

### M0: dependency and platform feasibility
- Verify the runtime release and all model licenses/hashes.
- Confirm WebView worker support on the app's supported Android range.
- Confirm the F-Droid build can reproduce/package the required non-executable assets.
- Record APK size and device memory expectations.

### M1: isolated engine spike
- Add a small F-Droid-only engine wrapper and worker protocol.
- Add request IDs, cancellation, bounded input sizes, timeouts, and typed errors.
- Load only verified local assets from app-private storage.
- Add tests for malformed messages, cancellation, timeout, and checksum mismatch.
- Do not connect the engine to note rendering until the spike passes.

### M2: Amethyst integration
- Implement the existing `TranslationPlatform` contract for the F-Droid flavor.
- Reuse account language preferences and the existing translation status UI.
- Preserve the original text and current cache semantics.
- Keep the Play flavor unchanged.

### M3: device validation
- Build both `assembleFdroidDebug` and `assemblePlayDebug`.
- Install the F-Droid debug APK on a real Android device.
- Test model download consent, checksum rejection, offline translation, cancellation, language blocking, cache clearing, and ordinary note rendering.
- Record device model, Android version, steps, results, and screenshots for UI changes.

## Acceptance criteria

- Translation succeeds with network disabled after the required model is installed.
- No note text is sent to a remote translation endpoint.
- No model/runtime is executed unless its pinned checksum passes.
- No Google-only library is added to the F-Droid source set.
- Unsupported languages, missing models, corrupt downloads, and engine failures leave the original note readable.
- Both Android flavors compile.
- A human contributor reviews the complete diff and manually tests the modified flow before any PR is opened.

## Current blockers

- The v0.4.5 runtime artifacts and specific model registry records/artifacts have not yet been pinned and independently checksum-verified.
- WebView/worker compatibility and F-Droid packaging/reproducibility have not yet been proven.
- No production translation engine or user-facing download flow is implemented.
