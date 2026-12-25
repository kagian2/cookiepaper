package com.cookieffa.cookiepaper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.net.ssl.HttpsURLConnection;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.repository.WorkspaceReader;
import org.eclipse.aether.repository.WorkspaceRepository;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Maven libraries built into the server jar (see bundled-libraries/index.txt), so plugins do not have to download them.
 * <p>
 * An artifact is only used when its exact group, artifact, version, classifier and type is in the index and its SHA-256
 * matches. Everything else takes the normal download path, so a plugin never gets another version than it asked for.
 * <p>
 * Three users: the plugin.yml {@code libraries} loader and Paper's MavenLibraryResolver ask {@link #WORKSPACE} first, and
 * plugins that download libraries themselves get the same bytes when they open the https address of a built-in file.
 */
@NullMarked
@ApiStatus.Internal
public final class BuiltInLibraries {

    private static final Logger LOGGER = LoggerFactory.getLogger("BuiltInLibraries");
    private static final String RESOURCES = "cookiepaper/libraries/";
    private static final Path LIBRARIES = Path.of("libraries");
    /** Where paperclip unpacks the libraries of the server itself. */
    private static final Path SERVER_LIBRARIES = Path.of(System.getProperty("bundlerRepoDir", ""), "libraries");
    /** Logs every address a plugin opens that is not a built-in file. */
    private static final boolean LOG_DOWNLOADS = Boolean.getBoolean("cookiepaper.logLibraryDownloads");

    /** Repositories that serve Maven Central's files, plus the ones named in the index. */
    private static final List<String> CENTRAL = List.of(
        "https://repo1.maven.org/maven2/",
        "https://repo.maven.apache.org/maven2/",
        "https://maven-central.storage-download.googleapis.com/maven2/",
        "https://maven-central-eu.storage-download.googleapis.com/maven2/",
        "https://maven-central-asia.storage-download.googleapis.com/maven2/"
    );

    /**
     * @param inJar false for a library of the server itself: it is not stored twice, paperclip unpacks it to libraries/
     */
    private record Entry(String sha256, boolean inJar) {
        private Path file(final String path) {
            return (this.inJar ? LIBRARIES : SERVER_LIBRARIES).resolve(path);
        }
    }

    private static Map<String, Entry> index = Map.of();
    private static List<String> repositories = CENTRAL;
    private static final Map<String, Path> READY = new ConcurrentHashMap<>();

    /** Finds built-in artifacts for the Maven resolver; it asks here before it looks at the disk or the network. */
    public static final WorkspaceReader WORKSPACE = new WorkspaceReader() {
        private final WorkspaceRepository repository = new WorkspaceRepository("cookiepaper");

        @Override
        public WorkspaceRepository getRepository() {
            return this.repository;
        }

        @Override
        public @Nullable File findArtifact(final Artifact artifact) {
            if (artifact.isSnapshot()) {
                return null;
            }
            final Path file = find(path(artifact));
            // Absolute, like the files of the normal local repository.
            return file == null ? null : file.toFile().getAbsoluteFile();
        }

        @Override
        public List<String> findVersions(final Artifact artifact) {
            return List.of(); // version ranges are always answered by the plugin's own repositories
        }
    };

    private BuiltInLibraries() {
    }

    /** Reads the index. Until this is called nothing is served, and every library is downloaded as usual. */
    public static void enable() {
        if (!index.isEmpty()) {
            return; // /reload
        }
        try (InputStream in = resource("index.txt")) {
            if (in == null) {
                return;
            }
            final Map<String, Entry> entries = new HashMap<>();
            final List<String> bases = new ArrayList<>(CENTRAL);
            for (final String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                final String[] parts = line.split(" ");
                if (line.startsWith("#") || parts.length != 3) {
                    continue;
                }
                switch (parts[0]) {
                    case "repository" -> bases.add(parts[2]);
                    case "jar", "server" -> entries.put(parts[2].intern(), new Entry(parts[1], parts[0].equals("jar")));
                    default -> LOGGER.warn("Unknown line in the built-in library index: {}", line);
                }
            }
            repositories = List.copyOf(bases);
            index = Map.copyOf(entries);
        } catch (final IOException e) {
            LOGGER.error("Could not read the built-in library index, plugins will download their libraries", e);
            return;
        }
        final URL plain;
        try {
            plain = URI.create("https://localhost/").toURL(); // made before the factory, so it keeps Java's own handler
            URL.setURLStreamHandlerFactory(protocol -> protocol.equals("https") ? new Handler(plain) : null);
        } catch (final Error | IOException e) {
            LOGGER.warn("Another URL handler is installed. Plugins that download libraries themselves will use the network: {}", e.toString());
        }
    }

    private static String path(final Artifact artifact) {
        final String classifier = artifact.getClassifier().isEmpty() ? "" : "-" + artifact.getClassifier();
        return artifact.getGroupId().replace('.', '/') + '/' + artifact.getArtifactId() + '/' + artifact.getVersion() + '/'
            + artifact.getArtifactId() + '-' + artifact.getVersion() + classifier + '.' + artifact.getExtension();
    }

    /** The file in libraries/ for a built-in artifact, unpacked or repaired if needed; null when it is not built in. */
    private static @Nullable Path find(final String path) {
        final Entry entry = index.get(path);
        if (entry == null) {
            return null;
        }
        final Path ready = READY.get(path);
        if (ready != null && Files.exists(ready)) {
            return ready;
        }
        final Path target = entry.file(path);
        try {
            synchronized (entry) {
                if (!Files.isRegularFile(target) || !entry.sha256().equals(hash("SHA-256", Files.readAllBytes(target)))) {
                    final byte @Nullable [] bytes = entry.inJar() ? read(path, entry) : null;
                    if (bytes == null) {
                        return null;
                    }
                    Files.createDirectories(target.getParent());
                    final Path temporary = target.resolveSibling(target.getFileName() + ".cookiepaper.tmp");
                    Files.write(temporary, bytes);
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            READY.put(path, target);
            return target;
        } catch (final IOException e) {
            LOGGER.warn("Could not unpack the built-in library {}, using the normal download: {}", path, e.toString());
            return null;
        }
    }

    /** The checked bytes of a built-in file, or null when they are not there or damaged. */
    private static byte @Nullable [] read(final String path, final Entry entry) throws IOException {
        final byte[] bytes;
        if (entry.inJar()) {
            try (InputStream in = resource(path)) {
                if (in == null) {
                    return null;
                }
                bytes = in.readAllBytes();
            }
        } else {
            final Path file = entry.file(path);
            if (!Files.isRegularFile(file)) {
                return null;
            }
            bytes = Files.readAllBytes(file);
        }
        return entry.sha256().equals(hash("SHA-256", bytes)) ? bytes : null;
    }

    private static @Nullable InputStream resource(final String name) {
        return open(RESOURCES + name);
    }

    /** Opens a file of the server jar. Paperclip and the bundler keep the big files in the outer jar, on the system class path. */
    public static @Nullable InputStream open(final String name) {
        final InputStream outer = ClassLoader.getSystemResourceAsStream(name);
        return outer != null ? outer : BuiltInLibraries.class.getClassLoader().getResourceAsStream(name);
    }

    private static String hash(final String algorithm, final byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(bytes));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What a plugin gets for an https address: the built-in file, a checksum of one, or null for the network. */
    private static byte @Nullable [] serve(final URL url) {
        final String address = url.toExternalForm();
        for (final String repository : repositories) {
            if (!address.startsWith(repository)) {
                continue;
            }
            String path = address.substring(repository.length());
            while (path.startsWith("/")) {
                path = path.substring(1); // some plugins write maven2//group
            }
            String algorithm = null;
            for (final Map.Entry<String, String> checksum : CHECKSUMS.entrySet()) {
                if (path.endsWith(checksum.getKey())) {
                    path = path.substring(0, path.length() - checksum.getKey().length());
                    algorithm = checksum.getValue();
                }
            }
            final Entry entry = index.get(path);
            if (entry != null) {
                try {
                    final byte @Nullable [] bytes = read(path, entry);
                    return bytes == null || algorithm == null ? bytes : hash(algorithm, bytes).getBytes(StandardCharsets.US_ASCII);
                } catch (final IOException e) {
                    LOGGER.warn("Could not read the built-in library {}, using the network: {}", path, e.toString());
                }
            }
            break;
        }
        if (LOG_DOWNLOADS) {
            LOGGER.info("Not built in: {}", address);
        }
        return null;
    }

    private static final Map<String, String> CHECKSUMS = Map.of(".sha1", "SHA-1", ".md5", "MD5", ".sha256", "SHA-256", ".sha512", "SHA-512");

    /** Java's https handler, except for the addresses of built-in files. */
    private static final class Handler extends URLStreamHandler {
        private final URL plain;

        private Handler(final URL plain) {
            this.plain = plain;
        }

        @Override
        protected int getDefaultPort() {
            return 443;
        }

        @Override
        protected URLConnection openConnection(final URL url) throws IOException {
            final byte @Nullable [] bytes = serve(url);
            return bytes != null ? new Connection(url, bytes) : this.network(url).openConnection();
        }

        @Override
        protected URLConnection openConnection(final URL url, final Proxy proxy) throws IOException {
            final byte @Nullable [] bytes = serve(url);
            return bytes != null ? new Connection(url, bytes) : this.network(url).openConnection(proxy);
        }

        /** The same address with Java's own handler: a URL made from a context keeps the handler of that context. */
        @SuppressWarnings("deprecation")
        private URL network(final URL url) throws IOException {
            return new URL(this.plain, url.toExternalForm());
        }
    }

    /** An answered request. It is a https connection because plugins cast it to one. */
    private static final class Connection extends HttpsURLConnection {
        private final byte[] bytes;
        private final Map<String, String> headers = new LinkedHashMap<>();

        private Connection(final URL url, final byte[] bytes) {
            super(url);
            this.bytes = bytes;
            this.headers.put("Content-Type", "application/octet-stream");
            this.headers.put("Content-Length", Integer.toString(bytes.length));
        }

        @Override
        public void connect() {
            this.connected = true;
        }

        @Override
        public void disconnect() {
        }

        @Override
        public boolean usingProxy() {
            return false;
        }

        @Override
        public int getResponseCode() {
            this.connect();
            return HttpURLConnection.HTTP_OK;
        }

        @Override
        public String getResponseMessage() {
            return "OK";
        }

        @Override
        public InputStream getInputStream() {
            this.connect();
            return new ByteArrayInputStream(this.method.equals("HEAD") ? new byte[0] : this.bytes);
        }

        @Override
        public @Nullable String getHeaderField(final String name) {
            for (final Map.Entry<String, String> header : this.headers.entrySet()) {
                if (header.getKey().equalsIgnoreCase(name)) {
                    return header.getValue();
                }
            }
            return null;
        }

        @Override
        public Map<String, List<String>> getHeaderFields() {
            final Map<String, List<String>> fields = new LinkedHashMap<>();
            this.headers.forEach((name, value) -> fields.put(name, List.of(value)));
            return fields;
        }

        @Override
        public String getCipherSuite() {
            return "TLS_NULL_WITH_NULL_NULL";
        }

        @Override
        public Certificate @Nullable [] getLocalCertificates() {
            return null;
        }

        @Override
        public Certificate[] getServerCertificates() {
            return new Certificate[0];
        }
    }
}
