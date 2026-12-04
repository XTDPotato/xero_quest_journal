import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Local HTTPS server for the FFmpeg in-game regression. Bind only to loopback. */
final class FfmpegDownloadFixture {
    public static void main(String[] args) throws Exception {
        Path executable = Path.of(args[0]);
        Path archive = Path.of(args[1]);
        var password = "test-only".toCharArray();
        if (!Files.isRegularFile(archive)) {
            try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
                zip.putNextEntry(new ZipEntry("fixture/bin/ffmpeg.exe"));
                Files.copy(executable, zip);
            }
        }
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(args[2]))) {
            store.load(input, password);
        }
        var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, password);
        var tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), null, null);
        var server = HttpsServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(args[3])), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> send(exchange, archive));
        server.start();
        System.out.println("HTTPS fixture ready");
    }

    private static void send(HttpExchange exchange, Path archive) throws IOException {
        try (exchange; var input = Files.newInputStream(archive)) {
            boolean chunked = exchange.getRequestURI().getPath().equals("/stream");
            long size = Files.size(archive);
            String validator = "\"xero-ffmpeg-fixture\"";
            var request = exchange.getRequestHeaders();
            var response = exchange.getResponseHeaders();
            String range = request.getFirst("Range");
            long start = 0;
            int status = 200;
            if (!chunked && validator.equals(request.getFirst("If-Range"))
                    && range != null && range.matches("bytes=[0-9]+-")) {
                start = Long.parseLong(range.substring(6, range.length() - 1));
                response.set("Content-Range", "bytes " + start + "-" + (size - 1) + "/" + size);
                status = 206;
                System.out.println("Resumed at byte " + start);
            }
            if (!chunked) response.set("ETag", validator);
            exchange.sendResponseHeaders(status, chunked ? 0 : size - start);
            input.skipNBytes(start);
            var output = exchange.getResponseBody();
            byte[] buffer = new byte[65536];
            for (int read; (read = input.read(buffer)) >= 0; ) {
                output.write(buffer, 0, read);
                start += read;
                if (start <= 3 * 1024 * 1024L) Thread.sleep(100);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
