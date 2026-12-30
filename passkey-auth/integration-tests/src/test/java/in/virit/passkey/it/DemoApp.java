package in.virit.passkey.it;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** One of the packaged demos, running in a process of its own. */
class DemoApp implements AutoCloseable {

    enum Platform {
        QUARKUS("../demo-quarkus/target/quarkus-app/quarkus-run.jar", "quarkus.http.port"),
        SPRING_BOOT("../demo-spring-boot/target/passkey-auth-demo-spring-boot-0.1.0-SNAPSHOT.jar", "server.port");

        private final Path jar;
        private final String portProperty;

        Platform(String jar, String portProperty) {
            this.jar = Path.of(jar);
            this.portProperty = portProperty;
        }
    }

    final URI address;
    private final Process process;
    private final Path log;

    DemoApp(Platform platform, Path usersDir, String... properties) throws Exception {
        int port = freePort();
        address = URI.create("http://localhost:" + port + "/");
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-D" + platform.portProperty + "=" + port, "-Dpasskey.users-dir=" + usersDir));
        for (String property : properties) {
            command.add("-D" + property);
        }
        command.addAll(List.of("-jar", platform.jar.toString()));
        log = Path.of("target", platform + "-" + port + ".log");
        Files.createDirectories(log.getParent());
        process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        waitUntilUp(log);
    }

    URI at(String path) {
        return address.resolve(path);
    }

    String log() throws IOException {
        return Files.readString(log);
    }

    /** The link for registering the first administrator, as someone reading the log finds it. */
    String setupLink() throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline)) {
            var link = Pattern.compile("http\\S+/login\\?setup=\\S+").matcher(Files.readString(log));
            if (link.find()) {
                return link.group();
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("No setup link in " + log.toAbsolutePath());
    }

    private void waitUntilUp(Path log) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
        try (HttpClient client = HttpClient.newHttpClient()) {
            while (true) {
                try {
                    client.send(HttpRequest.newBuilder(address).build(), HttpResponse.BodyHandlers.discarding());
                    return;
                } catch (IOException notYet) {
                    if (!process.isAlive() || Instant.now().isAfter(deadline)) {
                        close();
                        throw new IllegalStateException("Did not start, see " + log.toAbsolutePath(), notYet);
                    }
                    Thread.sleep(200);
                }
            }
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    @Override
    public void close() throws Exception {
        process.destroy();
        process.waitFor();
    }
}
