# F-Droid offline translation: implementation plan

## Status

Design and dependency-verification spike only. This document does not claim that offline translation is implemented or that a debug APK can be built yet.

## Goal

Add opt-in, on-device translation to the F-Droid Android flavor without sending note text to a translation service. The first milestone is limited to public Nostr notes. Direct messages, drafts, profile fields, and other private or user-authored content are out of scope.

## Existing integration points

- Shared API: `commonsUI/src/commonMain/kotlin/com/vitorpamplona/amethyst/commons/ui/components/TranslationPlatform.kt`
- Shared result model: `commonsUI/src/commonMain/kotlin/com/vitorpamplona/amethyst/commons/ui/components/TranslationConfig.kt`
- F-Droid platform binding: `amethyst/src/fdroid/java/com/vitorpamplona/amethyst/ui/components/FlavorTranslationPlatform.kt`
- F-Droid service stub: `amethyst/src/fdroid/java/com/vitorpamplona/amethyst/service/lang/LanguageTranslatorService.kt`
- Play implementation is a reference for Amethyst's current language preferences, model-download settings, cache behavior, and translation UI. It must not be reused as an F-Droid dependency because it relies on Google ML Kit.

## Candidate engine

Evaluate the stable Bergamot Translator WebAssembly v0.4.5 release as the first candidate; do not pin the moving "Latest Build". The official GitHub release is tagged to source commit `05a8778` and exposes these browser-runtime assets:

- `bergamot-translator-worker.js`: 82,410 bytes.
- `bergamot-translator-worker.wasm`: 5,175,782 bytes.

The release API reports no asset digest for either file. These sizes and the tag/commit identify the upstream assets, but they are not integrity verification. Before checking either file into this repository or loading it, download the exact release assets in a controlled build, calculate SHA-256 independently, and record the results. The release is dated June 2022, so its age and compatibility with current Android WebView must be evaluated rather than assumed.

Mozilla's current translations project publishes the model registry and says released model files are MPL-2.0; a Mozilla maintainer also confirmed the released model weights use MPL-2.0 in issue #1434. The older firefox-translations-models repository is archived, so use the current Mozilla translations project and its model registry rather than the archived repository.

### Initial model candidate: English to Spanish

The official registry at `https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/db/models.json` was inspected. Its generated timestamp is `2026-12-20T00:44:04Z`. The `en-es` entry marked `releaseStatus: Release` identifies:

- Architecture: `base-memory`.
- Model ID: `retrain_hr_fix_names_CUAEXUHoQum_cFqh-ZAryw`.
- Model artifact: `models/en-es/retrain_hr_fix_names_CUAEXUHoQum_cFqh-ZAryw/exported/model.enes.intgemm.alphas.bin.gz`.
- Uncompressed model size: 31,561,787 bytes.
- Registry's uncompressed model SHA-256: `3b1c399511c01c84c36fae5c0524df44096288efdc8236e182b5c97d7ad2244c`.
- Lexical shortlist: `models/en-es/retrain_hr_fix_names_CUAEXUHoQum_cFqh-ZAryw/exported/lex.50.50.enes.s2t.bin.gz`.
- Vocabulary: `models/en-es/retrain_hr_fix_names_CUAEXUHoQum_cFqh-ZAryw/exported/vocab.enes.spm.gz`.

The registry hash is explicitly for the uncompressed model file, not the downloaded gzip object. The registry excerpt does not provide corresponding hashes for the lexical shortlist or vocabulary. Do not treat the model as fully verified until all three downloaded artifacts have independently checked integrity values and the expected decompressed model hash matches. Pin the registry snapshot or selected record in source control so later registry changes cannot silently change the dependency.

Before integrating the engine, verify:
- exact v0.4.5 runtime JavaScript/WASM assets, immutable source revision, and independently calculated SHA-256 values;
- all selected model artifact URLs, exact record/version, integrity hashes, and MPL-2.0 license evidence;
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

- Bergamot v0.4.5 is an older release; runtime assets are identified but not yet downloaded and independently checksum-verified.
- The English-to-Spanish release model is identified in Mozilla's current registry, but the model, lexical shortlist, and vocabulary have not been downloaded and fully integrity-verified.
- WebView/worker compatibility and F-Droid packaging/reproducibility have not yet been proven.
- No production translation engine or user-facing download flow is implemented.
