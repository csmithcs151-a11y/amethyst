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

## Reference implementation review (December 2026)

The Amethyst maintainer pointed contributors to two merged Feeder pull requests as implementation references:

- [Feeder PR #1147](https://github.com/spacecowboy/Feeder/pull/1147) demonstrates an app-integrated Bergamot WebAssembly worker, a WebView bridge, app-private model storage, model-pair resolution, SHA-256 verification, and offline reuse.
- [Feeder PR #1213](https://github.com/spacecowboy/Feeder/pull/1213) removes the prebuilt WASM binary from the APK and changes the runtime to an explicit, checksum-verified download after user consent. This was done to address F-Droid scanner concerns about shipping executable WebAssembly in the source/APK.

These are architectural references only. Feeder is GPL-3.0; do not copy or adapt its implementation code into this MIT-licensed project. Implement the bridge, model manager, and UI independently, with Amethyst's own tests and security review.

The PRs establish a more concrete candidate design than the initial sketch:

1. Keep the translator inside Amethyst, using a tightly restricted local WebView and worker. Do not require a companion app or a remote translation service.
2. Treat the WebAssembly runtime separately from language models. Present a clear opt-in download prompt for the executable runtime, verify its pinned SHA-256 before storing or loading it, and keep it in app-private storage.
3. Download only the requested language-pair model files, verify every available integrity value, retain them for offline use, and never silently substitute a different registry record.
4. Keep translation invocation bounded and cancellable. Preserve the original note on all failures and do not expose a general-purpose JavaScript bridge.
5. Do not infer that Feeder's implementation or its F-Droid acceptance automatically proves this implementation safe or acceptable. Amethyst must independently validate the exact assets, WebView behavior, F-Droid packaging policy, and supported Android range.

The upstream discussion also confirms that a separate Offline Translator app / AIDL integration is not sufficient for the sponsor's bounty: the sponsor explicitly requested translation integrated into Amethyst. The integrated Bergamot path remains the direction to evaluate.

## Updated feasibility facts

- Amethyst's Android minimum SDK is API 26.
- The existing F-Droid flavor has no translation engine; its platform implementation is TranslationPlatform.None and its service stub only exposes clear().
- The shared TranslationPlatform contract already provides the UI integration seam, including translated rendering, a simple translation lookup, cached translation lookup, model-download capability, and source-language blocking.
- No existing Android WebView/WebViewAssetLoader usage was found in the Amethyst source search. The prototype must therefore own WebView lifecycle, local asset loading, worker support, and bridge hardening rather than relying on an established in-app pattern.
- The current asset workflow verifies download integrity and the Mozilla model's published uncompressed SHA-256. It does not instantiate Bergamot or prove a translation result. Runtime compatibility and a real translation smoke test remain mandatory.

## Verified asset SHA-256 values

The successful GitHub Actions run [50693102399](https://github.com/csmithcs151-a11y/amethyst/actions/runs/50693102399) downloaded the pinned assets and emitted the following SHA-256 values in artifact `offline-translation-asset-checksums` (artifact ID `17392324304`). These are the exact downloaded-file hashes from that run:

| Asset | SHA-256 |
|---|---|
| Bergamot v0.4.5 `bergamot-translator-worker.js` | `c119d3af0995aae1747c904f8db8e49447144330e4c7bf0ace410a6a0e22edf0` |
| Bergamot v0.4.5 `bergamot-translator-worker.wasm` | `492c78592c29362ba27c22e5bf1a6a1e70af46341af4089dcffdf99cee1527dc` |
| Mozilla `model.enes.intgemm.alphas.bin.gz` | `fe4025fde24a4d5f80533cfb7acd53d0eb7f194dfc2d8f427f0d4563cfb6ac06` |
| Mozilla `lex.50.50.enes.s2t.bin.gz` | `37a067966f28ff0ba430fddb7412bc5b07afa2cd2fd5a46d9ad74045a1a06380` |
| Mozilla `vocab.enes.spm.gz` | `ae2760c04bc6eb5362b16e5c2f145c376bb04bac421c33ba3c0766805e6f03b3` |

The workflow also gunzips the model, verifies its uncompressed SHA-256 against Mozilla's published registry value, and checks gzip integrity for all three model files. The lexical-shortlist and vocabulary hashes above are independently calculated download hashes; the registry record does not publish expected hashes for those two files. These values are a reproducible pin for the selected assets, not a publisher signature. A future asset update must be reviewed and re-pinned deliberately.

## Bergamot v0.4.5 worker integration finding

Inspection of the exact v0.4.5 source shows that the two release assets are Emscripten glue (`bergamot-translator-worker.js`) and its WASM binary, not a complete app-facing message worker. The upstream `wasm/node-test.js` demonstrates the lower-level API: provide `Module.wasmBinary`, wait for `onRuntimeInitialized`, fetch the model files, create `Module.AlignedMemory` buffers with the required alignments, construct `Module.TranslationModel` and `Module.BlockingService`, then translate through `VectorString` and `VectorResponseOptions`.

Therefore Amethyst needs its own small, version-matched worker adapter. Do not mix the newer `wasm/module` npm wrapper API with the older v0.4.5 generated runtime unless compatibility is demonstrated. The adapter will be independently authored, accept only bounded `en` to `es` public-note requests, load only same-origin app-private assets, and return request-ID-correlated results. A real browser/WebView translation smoke test is still required before claiming engine compatibility.

Upstream reference: https://github.com/browsermt/bergamot-translator/blob/v0.4.5/wasm/node-test.js
