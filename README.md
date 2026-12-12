# sori-desktop

The [Sori](https://github.com/akkun64/sori-plus) music player for Linux: the same look as the phone app (dark theme, blue tabs,
mini player, full player with synced lyrics), written for the desktop in Java/Swing.
It's a new program, not the Android app: it shares only sori-plus's YouTube Music, WARP and
JSON code, which is plain Java. A copy of it lives in [`shared/`](shared/).

> [!IMPORTANT]
> **This repository contains Samsung's images** (`res/`, from the phone app). Keep the
> repository private, and don't redistribute it or the jar built from it.

## What it does

- **Library tabs:** Playlists, Tracks, Albums, Artists and Folders, built from your music
  folders (default `~/Music`, change it in ⋮ → Music folders) and the YouTube songs you saved.
- **Playlists:** Favorite tracks, Most played, Recently played, Recently added, and your own.
- **YouTube Music:** the search button finds songs (click to play with its radio) and albums
  (open the album page; Play, Shuffle, Save, Download). Paste a playlist link to import it.
  You can sign in with a browser cookie to import your own playlists.
- **Offline downloads** of YouTube songs (right-click → Download for offline).
- **Synced lyrics** from LRCLIB (or a `.lrc` file next to a local song): click the album art in
  the player to show or hide them.
- **Queue** that's kept between runs, shuffle, repeat all/one, volume.

Right-click anything for more actions.

| Keys | |
| --- | --- |
| Space | Play / pause |
| Ctrl+→ / Ctrl+← | Next / previous song |
| → / ← | Seek 5 seconds |
| ↑ / ↓ | Volume |
| Ctrl+F | Search YouTube Music |
| Ctrl+P | Show / hide the player |
| Esc | Back |

## The app's own images

The buttons, icons, placeholders, seek bars and tab backgrounds are the phone app's own images,
copied from sori-plus's `app/res` into [`res/`](res/). They are Samsung's. Without them the app falls back
to its own drawn icons.

## Build and install

Needs Java 21+, mpv (plays the audio) and ffmpeg (reads tags and album art of local files).

```sh
./build.sh             # builds build/sori-desktop.jar
./sori-desktop         # runs it from the source tree
./install.sh           # installs ~/.local/bin/sori and an app-menu entry
./install.sh --uninstall
```

Your library, playlists, downloads and settings are in `~/.local/share/sori`; art and lyrics
caches are in `~/.cache/sori`.

## Settings for odd setups

| Variable | Effect |
| --- | --- |
| `SORI_SCALE` | UI scale (default: niri's output scale, else 1) |
| `SORI_MPV_OPTS` | Extra mpv options, e.g. `--audio-device=pipewire/…` |
| `SORI_JAVA_HOME` | Java 21+ to use if it isn't found in `/usr/lib/jvm` |
| `SORI_DEBUG=1` | Log streaming details to the terminal |

## For developers

`java -Djava.awt.headless=true -cp build/sori-desktop.jar com.sori.desktop.Main --shots DIR`
renders the main screens to PNG files without opening a window. It uses live YouTube Music
results, so run it with `XDG_DATA_HOME`/`XDG_CACHE_HOME` pointed at a scratch folder to keep
your own library out of it. `SORI_SNAPSHOT=file.png` makes a running app save a picture of its
window after 4 seconds.

### Shared code

`shared/com/sori/plus/{yt,net}` is a copy of the same folders in sori-plus's `java/`. Fix
YouTube or WARP problems there first, then copy them over:

```sh
scripts/sync-shared.sh ../sori-plus   # path to a sori-plus checkout
```

## License

The code in this repository (`src/`, `scripts/`, the build scripts and docs), and the copy of
sori-plus's code in `shared/`, is licensed under the [GNU GPL v3](LICENSE). The images in `res/`
are Samsung's and aren't covered by it.
