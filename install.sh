#!/usr/bin/env bash
# Install Sori for desktop for the current user:
#   ~/.local/share/sori/sori-desktop.jar, ~/.local/bin/sori, an app-menu entry and an icon.
# Uninstall: ./install.sh --uninstall (your library in ~/.local/share/sori is kept).
set -euo pipefail
cd "$(dirname "$0")"
DATA=${XDG_DATA_HOME:-$HOME/.local/share}
BIN=$HOME/.local/bin
if [ "${1:-}" = "--uninstall" ]; then
    rm -f "$BIN/sori" "$DATA/applications/sori.desktop" "$DATA/sori/sori-desktop.jar"
    rm -f "$DATA"/icons/hicolor/*/apps/sori.png
    echo "Removed Sori (library and downloads in $DATA/sori are kept)"
    exit 0
fi
command -v mpv >/dev/null || { echo "Sori needs mpv: install it first" >&2; exit 1; }
command -v ffprobe >/dev/null || echo "Note: without ffmpeg/ffprobe, local files can't be scanned" >&2
[ -f build/sori-desktop.jar ] || ./build.sh
mkdir -p "$DATA/sori" "$BIN" "$DATA/applications"
cp build/sori-desktop.jar "$DATA/sori/sori-desktop.jar"
sed "s|^HERE=.*|HERE=\"$DATA/sori\"|; s|\$HERE/build/sori-desktop.jar|\$HERE/sori-desktop.jar|" sori-desktop > "$BIN/sori"
chmod +x "$BIN/sori"
eval "$(sed -n '/^find_java()/,/^}/p' sori-desktop)"
JAVA=$(find_java)/bin/java
for s in 32 48 64 128 256; do
    mkdir -p "$DATA/icons/hicolor/${s}x${s}/apps"
    "$JAVA" -Djava.awt.headless=true -jar build/sori-desktop.jar --write-icon "$DATA/icons/hicolor/${s}x${s}/apps/sori.png" $s
done
cat > "$DATA/applications/sori.desktop" <<DESKTOP
[Desktop Entry]
Type=Application
Name=Sori
GenericName=Music player
Comment=Play your music and YouTube Music
Exec=$BIN/sori
Icon=sori
Terminal=false
Categories=AudioVideo;Audio;Player;
Keywords=music;player;youtube;lyrics;
StartupWMClass=sori
DESKTOP
command -v update-desktop-database >/dev/null && update-desktop-database "$DATA/applications" 2>/dev/null || true
echo "Installed: run 'sori' or open Sori from your app menu"
