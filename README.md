# Gezgin Multimedia

Android phone, tablet and Android TV multimedia application.

## Application
- Name: Gezgin Multimedia
- Package ID: `com.gezgin.multimedia`
- Visual identity: black and gold
- Interface language: Turkish
- Android phone, tablet and TV support

## Media and playback
- CloudStream extension and repository system, including the existing **Add to Program** flow.
- M3U/M3U8 IPTV playlist loading by URL or local file.
- Xtream Codes playlist URL generation from server, username and password.
- XMLTV EPG parsing with current and next programme display.
- In-app playback for supported HTTP(S) stream URLs.
- Local video and audio file selection through Android's Storage Access Framework.
- Folder browsing through Android document providers. SMB, WebDAV, cloud and USB sources appear only when the device has a compatible document provider installed and connected.
- Podcast RSS/Atom parsing. Playback is offered only when a direct media enclosure URL is present.
- External free and official content service shortcuts.

## Catalogs and integrations
- Nuvio/Stremio-style manifest, catalog and stream endpoint reader for compatible HTTP JSON addons.
- Nuvio endpoint: https://repo.bigbullapp.com/nuvio/manifest.json
- BigBull live catalog: https://katalog.bigbullapp.com/live/manifest.json
- BigBull badges data: https://bigbullapp.github.io/badges/bigbull-badges.json
- Existing CloudStream extension repositories remain separate from the Nuvio manifest reader.

## Live information
- Weather from Open-Meteo.
- Reference exchange rates from Frankfurter (not bank buy/sell rates).
- News headlines from TRT Haber RSS.
- Prayer times from AlAdhan calculation service (not official Diyanet timings).

## Player and device features
- Smart buffering and low-memory options.
- Equalizer and Chromecast support are present in the source; device-level compatibility still requires testing.
- GPS speedometer and supported phone sensor readings.
- Navigation hand-off to installed map applications.

## Known limitations
- Addon playback depends on each provider returning a direct HTTP(S) stream supported by the player. Torrent-only, DRM-protected and unsupported streams cannot be played by this integration.
- Network folder access depends on Android document providers; this app does not implement its own SMB/DLNA server discovery protocol.
- Android Auto certification/MediaLibraryService behavior and Chromecast playback need testing on compatible hardware.
- CarPlay is not an Android feature and requires a separate iOS application.
- Weather, currency, news and prayer-time services require internet access.
- Build success does not replace real-device playback, remote-control, permission and network testing.

## Build
GitHub Actions builds the Android APK from this repository's source.
