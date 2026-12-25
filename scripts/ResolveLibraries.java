import java.io.File;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.maven.repository.internal.MavenRepositorySystemUtils;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.connector.basic.BasicRepositoryConnectorFactory;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.LocalRepository;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.repository.RepositoryPolicy;
import org.eclipse.aether.resolution.DependencyRequest;
import org.eclipse.aether.spi.connector.RepositoryConnectorFactory;
import org.eclipse.aether.spi.connector.transport.TransporterFactory;
import org.eclipse.aether.transport.http.HttpTransporterFactory;

/**
 * Fills bundled-libraries/ and writes its index.txt from libraries.txt. Uses the same resolver and settings as the server,
 * so the result holds exactly the files a server would download. See bundled-libraries/README.md for how to run it.
 * Arguments: the bundled-libraries folder, and META-INF/libraries.list taken from a CookiePaper jar.
 */
public final class ResolveLibraries {
    private static final String MIRROR = "https://maven-central.storage-download.googleapis.com/maven2/";

    public static void main(final String[] args) throws Exception {
        final Path home = Path.of(args[0]);
        final Path store = home.resolve("files");
        final Map<String, List<String>> groups = new LinkedHashMap<>();
        final List<String[]> files = new ArrayList<>(); // repository, path
        final Set<String> repositories = new java.util.LinkedHashSet<>();
        String group = "";
        String repository = MIRROR;
        for (String line : Files.readAllLines(home.resolve("libraries.txt"))) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            } else if (line.startsWith("[")) {
                group = line;
                repository = MIRROR;
            } else if (line.startsWith("repository ")) {
                repository = line.substring(11);
                repositories.add(repository);
            } else if (line.startsWith("file ")) {
                files.add(new String[]{repository, line.substring(5)});
            } else if (line.startsWith("alone ")) { // resolved by itself, not together with the rest of the group
                groups.put(group + line, List.of(line.substring(6)));
            } else {
                groups.computeIfAbsent(group, key -> new ArrayList<>()).add(line);
            }
        }

        final var locator = MavenRepositorySystemUtils.newServiceLocator();
        locator.addService(RepositoryConnectorFactory.class, BasicRepositoryConnectorFactory.class);
        locator.addService(TransporterFactory.class, HttpTransporterFactory.class);
        final RepositorySystem system = locator.getService(RepositorySystem.class);
        final var session = MavenRepositorySystemUtils.newSession();
        session.setSystemProperties(System.getProperties());
        session.setChecksumPolicy(RepositoryPolicy.CHECKSUM_POLICY_FAIL);
        session.setLocalRepositoryManager(system.newLocalRepositoryManager(session, new LocalRepository(store.toFile())));
        final List<RemoteRepository> remotes = system.newResolutionRepositories(session, List.of(new RemoteRepository.Builder("central", "default", MIRROR).build()));
        for (final var entry : groups.entrySet()) {
            final List<Dependency> dependencies = entry.getValue().stream().map(name -> new Dependency(new DefaultArtifact(name), null)).toList();
            final var result = system.resolveDependencies(session, new DependencyRequest(new CollectRequest((Dependency) null, dependencies, remotes), null));
            System.out.println(entry.getKey() + " -> " + result.getArtifactResults().size() + " jars");
        }
        for (final String[] file : files) {
            final Path target = store.resolve(file[1]);
            if (Files.exists(target)) {
                continue;
            }
            final byte[] bytes = get(file[0] + file[1]);
            final String sha1 = new String(get(file[0] + file[1] + ".sha1")).trim().split("\\s")[0];
            if (!sha1.equalsIgnoreCase(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes)))) {
                throw new IllegalStateException("Wrong checksum: " + file[1]);
            }
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            System.out.println("file " + file[1]);
        }

        final Map<String, String> server = new HashMap<>();
        for (final String line : Files.readAllLines(Path.of(args[1]))) {
            final String[] parts = line.split("\t");
            server.put(parts[2], parts[0]);
        }
        final TreeMap<String, String> index = new TreeMap<>();
        long size = 0;
        final Set<String> known = new HashSet<>();
        try (var walk = Files.walk(store)) {
            for (final Path path : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                final String name = store.relativize(path).toString().replace(File.separatorChar, '/');
                if (!name.endsWith(".jar") && !name.endsWith(".pom")) {
                    continue;
                }
                final byte[] bytes = Files.readAllBytes(path);
                final String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                final boolean own = hash.equals(server.get(name));
                known.add(name);
                index.put(name, (own ? "server " : "jar ") + hash + " " + name);
                size += own ? 0 : bytes.length;
            }
        }
        final List<String> lines = new ArrayList<>();
        lines.add("# Written by scripts/ResolveLibraries.java from libraries.txt: <jar|server> <SHA-256> <Maven path>.");
        lines.add("# jar = stored in the CookiePaper jar, server = a library of the server itself, unpacked to libraries/ by paperclip.");
        repositories.forEach(url -> lines.add("repository - " + url));
        lines.addAll(index.values());
        Files.writeString(home.resolve("index.txt"), String.join("\n", lines) + "\n");
        System.out.println(index.size() + " files, " + size / 1024 + " KiB in the jar");
    }

    private static byte[] get(final String url) throws Exception {
        try (InputStream in = URI.create(url).toURL().openStream()) {
            return in.readAllBytes();
        }
    }
}
