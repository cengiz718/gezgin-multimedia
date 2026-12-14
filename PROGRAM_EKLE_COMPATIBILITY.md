# Gezgin Multimedia — “Programa Ekle” compatibility work

## Current verified state

- The FermataX mobile and Android Auto debug variants compile from the pinned upstream source.
- The original CloudStream-derived source remains in the repository root and is not part of the FermataX APKs.
- The original CloudStream extension manager remains available in that source tree; it has not been ported into FermataX.

## Why the old extension binaries cannot simply be copied

The legacy extension format is a CloudStream-specific repository manifest plus plugin-list JSON and downloadable `.cs3`/ZIP packages. The legacy runtime loads plugin classes with Android `PathClassLoader` and expects CloudStream types such as `MainAPI`, `ExtractorApi`, and CloudStream plugin metadata.

FermataX uses a different compiled add-on model: its `AddonRegistry` describes app modules, `AddonInfo` declares capabilities and dependencies, and `AddonLoader` instantiates classes implementing FermataX's `FermataAddon` interfaces. A CloudStream `.cs3` package does not implement these interfaces and is not a drop-in FermataX add-on. Executing arbitrary third-party DEX packages inside the new app would also require a separate security and compatibility review.

## Migration strategy

1. Keep the legacy extension manager and its source untouched until the replacement is ready.
2. Implement a native FermataX source-catalog screen using FermataX's add-on and media-library APIs; do not load CloudStream DEX files.
3. Add explicit adapters by source type:
   - M3U/M3U8 and Xtream/Stalker IPTV sources -> FermataX TV source model.
   - Podcast RSS/Atom feeds -> FermataX podcast module.
   - Stremio/Nuvio-compatible manifests -> a separately tested catalog adapter; do not assume every JSON manifest is a Stremio manifest.
   - CloudStream `.cs3` providers -> require a provider-by-provider port to FermataX interfaces or remain in the legacy app.
4. Validate each adapter with fixture manifests, malformed-input tests, URL/time-out handling, and an Android device playback test.
5. Only remove or hide the legacy path after the corresponding native replacement passes tests.

## User-supplied catalog endpoints awaiting schema validation

- `https://repo.bigbullapp.com/nuvio/manifest.json`
- `https://katalog.bigbullapp.com/live/manifest.json`
- `https://bigbullapp.github.io/badges/bigbull-badges.json`

These endpoints must be fetched and classified individually before they are mapped to a source adapter. Their presence in a list does not establish that they share one schema or are executable plugins.

## Acceptance criteria

- A user can add, inspect, disable, remove, and refresh a supported source from inside Gezgin Multimedia.
- Unsupported formats produce a clear explanation and never crash the app.
- Existing installed sources and favorites are not silently discarded during migration.
- Phone and Android Auto builds continue to compile after every migration step.
- The legacy source remains intact until feature parity is demonstrated.
