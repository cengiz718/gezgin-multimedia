# Gezgin Multimedia — “Programa Ekle” compatibility work

## Verified architecture

The legacy app's extension system is CloudStream-specific. Its repository manifest is:

- `iconUrl` (optional)
- `name`
- `description` (optional)
- `manifestVersion`
- `pluginLists` (URLs to plugin-list JSON files)

Each plugin-list entry uses CloudStream's `SitePlugin` shape, including `url`, `status`, `version`, `apiVersion`, `name`, `internalName`, `authors`, and optional description, repository, language, icon, file size, and SHA-256 hash metadata. The binary is a CloudStream `.cs3` or ZIP package. The legacy runtime loads it with Android `PathClassLoader` and expects CloudStream classes such as `MainAPI` and `ExtractorApi`.

FermataX does not use this binary contract. It has a static app-module/add-on registry; `AddonInfo` declares module class, dependencies, capabilities, and resolver schemes, and `AddonLoader` instantiates classes implementing FermataX `FermataAddon` interfaces. A CloudStream `.cs3` file is therefore not a FermataX add-on and cannot safely be installed by copying it into the new app.

## Current implementation boundary

- The legacy CloudStream-derived source and extension manager remain intact on the repository's `main` branch.
- The FermataX base is maintained separately on `fermatax-base`.
- FermataX already has native M3U/M3U8, Xtream, and Stalker source flows in its TV module, plus separate podcast and audiobook add-ons.
- The current TV source flow can accept a playlist location through its M3U source form; this is not yet a unified repository catalog and does not make CloudStream extensions compatible.
- The FermataX overlay now includes a source manager, Stremio-compatible catalog/meta/direct-stream browsing, Nuvio repository metadata browsing, CloudStream repository metadata browsing, and BigBull badge-filter matching. These readers now share a bounded HTTPS transport with redirect revalidation. These adapters are metadata/native-stream bridges; they do not execute CloudStream `.cs3` or Nuvio JavaScript providers.

## Migration plan

1. Keep the legacy extension manager and its source untouched until a tested replacement exists.
2. Build a native “Programa Ekle / Kaynaklar” catalog around FermataX's existing TV and media-library APIs.
3. Classify every submitted URL by schema before offering an action:
   - M3U/M3U8 -> native TV playlist source.
   - Xtream/Stalker account -> existing native account forms.
   - RSS/Atom -> native podcast source.
   - Stremio/Nuvio manifest -> dedicated catalog adapter only after confirming the actual manifest schema and item/stream model.
   - CloudStream repo manifest and `.cs3` binary -> not loadable as FermataX add-ons; providers need individual native ports.
   - Badge/catalog JSON -> metadata only unless a documented, tested resolver contract exists.
4. Add strict HTTPS/URL validation, response-size and timeout limits, schema validation, duplicate detection, and user-visible error messages. The current Stremio, Nuvio, CloudStream, and badge readers share a bounded HTTPS transport that follows up to five redirects, revalidates each destination, and rejects redirect loops or HTTP downgrade.
5. Test malformed JSON, redirects, slow/offline endpoints, unsupported schema versions, and playback on phone and Android Auto.
6. Preserve existing source IDs, favorites, and settings. Do not delete the legacy route until feature parity is demonstrated.

## User-supplied endpoints — configured, pending live/device verification

- `https://repo.bigbullapp.com/nuvio/manifest.json`
- `https://katalog.bigbullapp.com/live/manifest.json`
- `https://bigbullapp.github.io/badges/bigbull-badges.json`

These URLs are present in the preset-source list and are classified independently at runtime. A successful source registration only confirms that its manifest was read; it does not prove that every catalog item has a playable stream. Nuvio JavaScript providers and CloudStream `.cs3` plugins are still not executed by FermataX.

## Acceptance criteria

- Users can add, inspect, refresh, disable, and remove supported native sources in the app.
- Unsupported formats show a clear explanation and never crash the app.
- Existing sources and favorites survive migration.
- Phone and Android Auto variants continue to build.
- The legacy source remains intact until native replacements pass tests.
