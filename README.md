# SuritTV

An Android IPTV player for **phones, tablets, and Android TV**, built with **Kotlin**, **Jetpack Compose (Material 3)**, and **`libmpv`**.

## Key Features

- **Universal Stream Engine (`libmpv` + FFmpeg):** Plays HLS (`.m3u8`), MPEG-TS (`.ts`), RTMP, RTSP, UDP, and HTTP/HTTPS proxy streams with automatic pipe-header parsing (`|User-Agent=...&Referer=...`), hardware/software decoder fallback (`mediacodec-copy,mediacodec,no`), and automatic desktop `libmpv` header fallback.
- **Persistent Multi-Playlist Management:** Import local `.m3u` / `.m3u8` files or load remote playlist URLs—all playlists and active channels persist locally across restarts.
- **Full Android TV & Touch Support:**
  - Dedicated Leanback launcher integration (`LEANBACK_LAUNCHER`) and TV banner.
  - D-pad remote control navigation: `Up`/`Down` (or `CH+`/`CH-`) for instant channel zapping, `OK`/`Enter` to toggle fullscreen, and `Back` to exit fullscreen cleanly.
  - Auto-hiding OSD controls after 5 seconds of inactivity during fullscreen playback.
- **Crash-Loop & Background Safeguards:**
  - Validates stream URLs before native playback and automatically skips broken streams on restart if a native stream ever fails.
  - Lifecycle-aware playback pauses video and audio immediately when the app is minimized or closed.
- **In-Player Controls:** Audio track switching, subtitle track cycling, aspect ratio modes (`Fit`, `Zoom`, `Stretch`), mute toggle, category filtering, and live channel search.

## Tech Stack

- **Language:** Kotlin
- **UI:** Jetpack Compose, Material 3 (`SuritTvTheme` — Alpine Navy & Summit Orange)
- **Media Engine:** `dev.jdtech.mpv:libmpv`
- **Networking & Image Loading:** OkHttp, Coil

## Build Instructions

    git clone https://github.com/<your-username>/SuritTV.git
    cd SuritTV
    ./gradlew assembleDebug
