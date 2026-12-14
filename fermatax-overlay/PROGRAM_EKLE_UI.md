# Programa Ekle UI

The FermataX Folders screen includes the existing remote catalog entry and source manager. The HTTPS inspector classifies remote sources without executing remote code.

## Stremio catalogs
Stremio-compatible manifests can be browsed by catalog, metadata item, and direct HTTP(S) stream. Users can add one selected stream to the existing M3U library or bulk-import up to 300 metadata items from a selected catalog into one M3U playlist. Bulk import uses bounded parallel requests, skips unavailable items, and de-duplicates stream URLs.

## Nuvio repositories
Nuvio manifests with a `scrapers` array are recognized. The app lists provider metadata (name, description, version, supported types, formats, languages, and filename) and can hand the manifest URL to Android's app-link resolver so an installed Nuvio client may open it. Nuvio JavaScript provider files are not executed by FermataX; a compatible provider runtime would require a separate, security-reviewed integration.

## BigBull badges
Badge packs with `groups` and `filters` are recognized. Enabled filter regexes are compiled with bounded pattern length and matched against Stremio stream names/descriptions. Matching labels are shown in the stream picker and appended to imported M3U entry names. Badge image URLs are retained as metadata but are not rendered as image chips in the current native picker.

## Other source types
CloudStream repositories are listed as metadata only; .cs3 code is not executed. Generic JSON sources are registered but are not treated as playable catalogs. Existing single-stream add and folder-add actions remain available.
