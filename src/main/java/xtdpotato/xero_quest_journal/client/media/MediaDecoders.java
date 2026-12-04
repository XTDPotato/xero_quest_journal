package xtdpotato.xero_quest_journal.client.media;

import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

/** One capability table and decoder factory, shared by rendering, validation and file pickers. */
public final class MediaDecoders {
    public static final Set<String> BASIC_AUDIO = Set.of("ogg", "oga", "wav", "aif", "aiff", "au", "snd");
    public static final Set<String> EXTENDED_AUDIO = Set.of(
            "ogg", "oga", "wav", "aif", "aiff", "au", "snd", "mp3", "m4a", "aac", "flac", "opus");
    public static final Set<String> VIDEO = Set.of(
            "mp4", "m4v", "mov", "mkv", "webm", "avi", "flv", "m3u8");
    private MediaDecoders() {}

    public static boolean ffmpegAvailable() {
        return FfmpegInstallation.find() != null;
    }

    public static Set<String> extensions(boolean video) {
        return video ? VIDEO : EXTENDED_AUDIO;
    }

    public static MediaDecoder open(String input, boolean networkSource, boolean video) throws Exception {
        boolean local = !input.startsWith("http://") && !input.startsWith("https://");
        Exception basicFailure = null;
        // Optional codecs must not replace Minecraft's reliable basic-audio path.
        if (!video && local) {
            try { return new BuiltinAudioDecoder(Path.of(input)); }
            catch (UnsupportedAudioFileException | IllegalArgumentException unsupported) { basicFailure = unsupported; }
        }
        Path executable = FfmpegInstallation.find();
        if (executable != null) return new FfmpegExecutableDecoder(executable, input,
                input.startsWith("http://") || input.startsWith("https://"), video);
        throw new MissingFfmpegException("This format requires FFmpeg", basicFailure);
    }

    public static final class MissingFfmpegException extends IOException {
        public MissingFfmpegException(String message, Throwable cause) { super(message, cause); }
    }
}
