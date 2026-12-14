# Programa Ekle UI

The FermataX Folders screen includes the existing remote catalog entry and source manager. The HTTPS inspector classifies remote sources without executing remote code.

Stremio-compatible manifests can be browsed by catalog, metadata item, and direct HTTP(S) stream. Users can add one selected stream to the existing M3U library or bulk-import up to 300 metadata items from a selected catalog into one M3U playlist. Bulk import uses bounded parallel requests, skips unavailable items, and de-duplicates stream URLs.

CloudStream repositories are listed as metadata only; .cs3 code is not executed. Nuvio repositories and badge JSON endpoints are saved as metadata sources only in this build. Badge data is not yet parsed or rendered on stream cards.
