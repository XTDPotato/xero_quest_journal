# Media and FFmpeg

NeoForge 1.21.1 displays PNG, JPEG and BMP images and plays Ogg Vorbis, WAV, AIFF and AU audio directly. Video and formats such as MP3, AAC, M4A, FLAC and Opus require external FFmpeg on the client.

1. Import or play a file that needs FFmpeg. The game opens a setup dialog when FFmpeg is missing.
2. On Windows x64, choose Gyan, BtbN, or paste a trusted direct HTTPS ZIP link. Downloads install to `ffmpeg/ffmpeg.exe` in the current game instance.
3. The progress panel offers **Pause**, **Resume**, and **Cancel**. Select **Background** or press Esc to hide the panel. Use the top-right icon in the inventory or another screen to reopen it. The icon disappears automatically after installation. A mirror that does not support safe range requests starts the download over on resume.
4. Open **Settings → Tools → FFmpeg setup** to return to setup. Choose an existing folder with the executable at its root or inside `bin/`. If you placed the executable under the game's `ffmpeg/` or `ffmpeg/bin/` folder, select **Check again**.

An old Xero Quest Media companion can be removed from `mods` after upgrading. Saved media references still work. Remote playback accepts direct HTTP(S) media files. Live playlists are unsupported.
