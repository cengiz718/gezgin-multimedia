# Gezgin Multimedia

Android TV and mobile media application based on the upstream CloudX project.

## Build

GitHub Actions builds the `prereleaseDebug` APK. The workflow applies the Gezgin Multimedia application label and package ID to the upstream checkout before compiling.

## Integrated compatible repository

- BigBullApp CloudStream repository: https://repo.bigbullapp.com/repo.json
- WioSpor sports extensions: https://raw.githubusercontent.com/Wiojelt/WioSpor/main/repo.json
- MRC extensions: https://raw.githubusercontent.com/lepotane/MRC-builds/builds/repo.json
- TurkSinema: https://raw.githubusercontent.com/Wiojelt/TurkSinema/main/repo.json
- WioSinema: https://raw.githubusercontent.com/Wiojelt/WioSinema/builds/repo.json
- WioAnime: https://raw.githubusercontent.com/Wiojelt/WioAnime/builds/repo.json
- MegaWio (WioLand): https://raw.githubusercontent.com/Wiojelt/WioLand/builds/repo.json

These three CloudStream-compatible repositories are added as built-in sources in the Extensions screen. Existing user-added repositories and the app's existing library/bookmark features are preserved. ## Nuvio-only manifests

These are Nuvio addon/plugin endpoints and are not CloudStream repository manifests, so this CloudStream-derived Android app cannot load them as native extensions without a Nuvio-compatible addon runtime:

- https://repo.bigbullapp.com/nuvio/manifest.json
- https://katalog.bigbullapp.com/live/manifest.json
- Badge pack (Nuvio only): https://bigbullapp.github.io/badges/bigbull-badges.json

They are documented here rather than being incorrectly registered as CloudStream repositories.
