# Jellybox (NeoForge 1.21.1)

## Build

Needs JDK 21.

    ./gradlew build          (Windows: gradlew.bat build)

The mod is build/libs/jellybox-1.1.0.jar. Put it in your mods folder.
To test in a dev client: ./gradlew runClient

## Use

- Press M in a world (rebindable in Controls).
- Local files: put mp3, ogg or wav files in <game folder>/music, or set another folder.
- Jellyfin: create a key in Dashboard > API Keys, then enter the URL and key in
  Mods > Jellybox > Config. Click the Jellyfin button.
- Volume follows the Master and Jukebox/Note Blocks sliders.

Note: a Jellyfin API key has admin access and is stored in plain text in
config/jellybox-client.toml. Don't share that file, and use https outside your LAN.

## Limits

Lists up to 500 Jellyfin tracks (use search). No seek bar, and no local FLAC.

## Radio and boombox

- Both are in the Tools & Utilities creative tab and have crafting recipes.
- Radio: place it and right-click. Music fades out over 32 blocks and pans left/right.
- Boombox: right-click. Low, Medium and High sliders go from -12 to +12 dB.
- One song plays at a time; opening a device moves the music to it.
- Only you hear the music. On a server, the mod must be on the server and the client.
