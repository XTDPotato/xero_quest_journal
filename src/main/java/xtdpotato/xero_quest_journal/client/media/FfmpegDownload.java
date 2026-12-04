package xtdpotato.xero_quest_journal.client.media;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class FfmpegDownload {
    public enum Phase {
        DOWNLOADING, PAUSED, INSTALLING, CANCELLING, SUCCEEDED, CANCELLED, FAILED;

        public boolean active() { return ordinal() <= CANCELLING.ordinal(); }
    }

    public record Progress(Phase phase, long received, long total) {}

    private final URI source;
    private final boolean custom;
    private volatile Progress progress = new Progress(Phase.DOWNLOADING, 0, -1);
    private volatile IOException failure;
    private int revision;
    private boolean installed;

    private FfmpegDownload(URI source, boolean custom) {
        this.source = source;
        this.custom = custom;
    }

    public static FfmpegDownload start(URI source, boolean custom) {
        var download = new FfmpegDownload(source, custom);
        Thread.ofPlatform().daemon().name("xero-ffmpeg-download").start(download::run);
        return download;
    }

    public Progress progress() { return progress; }
    public IOException failure() { return failure; }
    public String host() { return source.getHost(); }

    public synchronized void pause() {
        if (progress.phase == Phase.DOWNLOADING) {
            revision++;
            setPhase(Phase.PAUSED);
        }
    }

    public synchronized void resume() {
        if (progress.phase == Phase.PAUSED) {
            setPhase(Phase.DOWNLOADING);
            notifyAll();
        }
    }

    public synchronized void cancel() {
        if (progress.phase.active() && !installed) {
            setPhase(Phase.CANCELLING);
            notifyAll();
        }
    }

    synchronized int awaitResume() throws InterruptedException, InterruptedIOException {
        while (progress.phase == Phase.PAUSED) wait();
        checkCancelled();
        return revision;
    }

    synchronized void checkpoint(int requestRevision) throws IOException {
        checkCancelled();
        if (revision != requestRevision) throw new PausedTransfer();
    }

    synchronized void update(int requestRevision, long received, long total) throws IOException {
        checkpoint(requestRevision);
        progress = new Progress(Phase.DOWNLOADING, received, total);
    }

    synchronized void beginInstall(int requestRevision, long size) throws IOException {
        checkpoint(requestRevision);
        progress = new Progress(Phase.INSTALLING, size, size);
    }

    synchronized void checkCancelled() throws InterruptedIOException {
        if (progress.phase == Phase.CANCELLING) throw new InterruptedIOException("FFmpeg download cancelled");
    }

    synchronized void install(Path executable, Path target) throws IOException {
        checkCancelled();
        Files.move(executable, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        installed = true;
    }

    private void setPhase(Phase phase) {
        progress = new Progress(phase, progress.received, progress.total);
    }

    private void run() {
        try {
            FfmpegInstallation.download(source, custom, this);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            failure = new InterruptedIOException("FFmpeg download interrupted");
        } catch (IOException error) {
            failure = error;
        } catch (RuntimeException error) {
            failure = new IOException("FFmpeg installation failed", error);
        } finally {
            synchronized (this) {
                if (installed) setPhase(Phase.SUCCEEDED);
                else if (progress.phase == Phase.CANCELLING) setPhase(Phase.CANCELLED);
                else setPhase(Phase.FAILED);
            }
        }
    }

    static final class PausedTransfer extends IOException {}
}
