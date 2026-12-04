package ru.neonpaws.launcher;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class GameInstallation {
    static final String VERSION = "1.21.1";
    static final String LOADER = "0.16.14";
    static final String RELEASE = "1.1.0";
    private static final String FABRIC_API = "fabric-api-0.115.6+1.21.1.jar";
    private static final String MOJANG_MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String FABRIC_PROFILE = "https://meta.fabricmc.net/v2/versions/loader/"
            + VERSION + "/" + LOADER + "/profile/json";
    private static final Set<String> DOWNLOAD_HOSTS = Set.of("piston-meta.mojang.com", "piston-data.mojang.com",
            "launcher.mojang.com", "launchermeta.mojang.com", "libraries.minecraft.net",
            "resources.download.minecraft.net", "meta.fabricmc.net", "maven.fabricmc.net");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final String PLATFORM = platform();

    private final Path root;
    private final Path game;
    private final Path assets;
    private final Path libraries;
    private final Path natives;

    private record Download(String url, Path file, String hash, String algorithm) {
        static Download mojang(JsonObject data, Path path) {
            return new Download(data.get("url").getAsString(), path, data.get("sha1").getAsString(), "SHA-1");
        }
    }

    record Profile(JsonObject vanilla, JsonObject fabric, List<Path> classpath) { }

    GameInstallation(Path root) {
        this.root = root.toAbsolutePath().normalize();
        game = this.root.resolve("game");
        assets = this.root.resolve("assets");
        libraries = this.root.resolve("libraries");
        natives = this.root.resolve("natives").resolve(VERSION);
    }

    static Path defaultRoot() {
        String appData = System.getenv("APPDATA");
        Path home = Path.of(System.getProperty("user.home"));
        if (PLATFORM.equals("windows")) {
            return (appData == null || appData.isBlank() ? home.resolve("AppData/Roaming") : Path.of(appData))
                    .resolve("NeonPaws");
        }
        if (PLATFORM.equals("osx")) {
            return home.resolve("Library/Application Support/NeonPaws");
        }
        return home.resolve(".local/share/NeonPaws");
    }

    Profile prepare(Consumer<String> progress) throws IOException, InterruptedException {
        progress.accept("Читаю сведения о Minecraft и Fabric…");
        Path versions = root.resolve("versions");
        JsonObject vanilla = cachedVersion(versions);
        JsonObject fabric = cachedFabric(versions);
        JsonObject assetIndex = vanilla.getAsJsonObject("assetIndex");
        Path indexFile = assets.resolve("indexes").resolve(assetIndex.get("id").getAsString() + ".json");
        install(Download.mojang(assetIndex, indexFile));
        JsonObject resources = readJson(indexFile).getAsJsonObject("objects");

        Map<String, Download> classpath = libraries(vanilla, fabric);
        Path client = versions.resolve(VERSION + ".jar");
        Map<Path, Download> downloads = new LinkedHashMap<>();
        add(downloads, Download.mojang(vanilla.getAsJsonObject("downloads").getAsJsonObject("client"), client));
        classpath.values().forEach(file -> add(downloads, file));
        for (JsonElement value : resources.asMap().values()) {
            String hash = value.getAsJsonObject().get("hash").getAsString();
            if (!hash.matches("[0-9a-f]{40}")) {
                throw new IOException("Некорректная контрольная сумма ресурса Minecraft.");
            }
            String location = hash.substring(0, 2) + "/" + hash;
            add(downloads, new Download("https://resources.download.minecraft.net/" + location,
                    assets.resolve("objects").resolve(location), hash, "SHA-1"));
        }
        installAll(List.copyOf(downloads.values()), progress);
        Files.createDirectories(natives);
        Path mods = game.resolve("mods");
        Files.createDirectories(mods);
        installMod("/neon-paws-mod.jar", mods.resolve("neon-paws.jar"));
        installMod("/" + FABRIC_API, mods.resolve(FABRIC_API));
        List<Path> jars = new ArrayList<>();
        classpath.values().forEach(file -> jars.add(file.file()));
        jars.add(client);
        return new Profile(vanilla, fabric, List.copyOf(jars));
    }

    Process start(Profile profile, MicrosoftLogin.Session session, String clientId, int memoryMb) throws IOException {
        return new ProcessBuilder(command(profile, session, clientId, memoryMb))
                .directory(game.toFile()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }

    List<String> command(Profile profile, MicrosoftLogin.Session session, String clientId, int memoryMb) throws IOException {
        String version = profile.fabric().get("id").getAsString();
        Map<String, String> vars = Map.ofEntries(
                Map.entry("auth_player_name", session.name()), Map.entry("auth_uuid", session.uuid()),
                Map.entry("auth_access_token", session.accessToken()), Map.entry("auth_xuid", session.xuid()),
                Map.entry("clientid", clientId), Map.entry("user_type", "msa"), Map.entry("version_type", "release"),
                Map.entry("version_name", version), Map.entry("game_directory", game.toString()),
                Map.entry("assets_root", assets.toString()),
                Map.entry("assets_index_name", profile.vanilla().getAsJsonObject("assetIndex").get("id").getAsString()),
                Map.entry("natives_directory", natives.toString()), Map.entry("launcher_name", "NeonPaws"),
                Map.entry("launcher_version", RELEASE), Map.entry("classpath",
                        String.join(java.io.File.pathSeparator, profile.classpath().stream().map(Path::toString).toList())));
        String binary = PLATFORM.equals("windows") ? "javaw.exe" : "java";
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", binary).toString(),
                "-Xms512M", "-Xmx" + memoryMb + "M"));
        addArguments(command, profile.vanilla(), "jvm", vars);
        addArguments(command, profile.fabric(), "jvm", vars);
        command.add(profile.fabric().get("mainClass").getAsString());
        addArguments(command, profile.vanilla(), "game", vars);
        addArguments(command, profile.fabric(), "game", vars);
        return List.copyOf(command);
    }

    private static JsonObject cachedVersion(Path versions) throws IOException, InterruptedException {
        Path descriptor = versions.resolve(VERSION + ".json");
        if (Files.notExists(descriptor)) {
            JsonArray available = fetchJson(MOJANG_MANIFEST).getAsJsonArray("versions");
            for (JsonElement element : available) {
                JsonObject version = element.getAsJsonObject();
                if (VERSION.equals(version.get("id").getAsString())) {
                    install(Download.mojang(version, descriptor));
                    break;
                }
            }
        }
        return readJson(descriptor);
    }

    private static JsonObject cachedFabric(Path versions) throws IOException, InterruptedException {
        Path descriptor = versions.resolve("fabric-" + LOADER + "-" + VERSION + ".json");
        if (Files.notExists(descriptor)) {
            JsonObject data = fetchJson(FABRIC_PROFILE);
            if (!VERSION.equals(data.get("inheritsFrom").getAsString())
                    || !"net.fabricmc.loader.impl.launch.knot.KnotClient".equals(data.get("mainClass").getAsString())) {
                throw new IOException("Fabric вернул неожиданный профиль Minecraft.");
            }
            Path temporary = Files.createTempFile(versions, ".fabric-", ".json");
            try {
                Files.writeString(temporary, data.toString());
                replace(temporary, descriptor);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
        return readJson(descriptor);
    }

    private Map<String, Download> libraries(JsonObject vanilla, JsonObject fabric) throws IOException, InterruptedException {
        Map<String, Download> result = new LinkedHashMap<>();
        for (JsonElement element : fabric.getAsJsonArray("libraries")) {
            JsonObject library = element.getAsJsonObject();
            String[] coordinate = library.get("name").getAsString().split(":");
            if (coordinate.length != 3 || !String.join(":", coordinate).matches("[A-Za-z0-9_.+:-]+")) {
                throw new IOException("Fabric вернул некорректное имя библиотеки.");
            }
            String location = coordinate[0].replace('.', '/') + "/" + coordinate[1] + "/" + coordinate[2]
                    + "/" + coordinate[1] + "-" + coordinate[2] + ".jar";
            String url = library.get("url").getAsString() + location;
            String hash = library.has("sha256") ? library.get("sha256").getAsString() : "";
            String algorithm = "SHA-256";
            if (hash.isEmpty()) {
                hash = requestText(url + ".sha1").strip().split("\\s+")[0];
                algorithm = "SHA-1";
            }
            if (!hash.matches(algorithm.equals("SHA-256") ? "[0-9a-f]{64}" : "[0-9a-f]{40}")) {
                throw new IOException("Fabric вернул некорректную контрольную сумму.");
            }
            result.put(key(coordinate), new Download(url, under(libraries, location), hash, algorithm));
        }
        for (JsonElement element : vanilla.getAsJsonArray("libraries")) {
            JsonObject library = element.getAsJsonObject();
            if (!allowed(library)) {
                continue;
            }
            JsonObject artifact = library.getAsJsonObject("downloads").getAsJsonObject("artifact");
            String[] coordinate = library.get("name").getAsString().split(":");
            if (coordinate.length == 4 && coordinate[3].startsWith("natives-") && !nativeForMachine(coordinate[3])) {
                continue;
            }
            result.putIfAbsent(key(coordinate), Download.mojang(artifact,
                    under(libraries, artifact.get("path").getAsString())));
        }
        return result;
    }

    private static void addArguments(List<String> command, JsonObject descriptor, String category,
                                     Map<String, String> variables) throws IOException {
        for (JsonElement argument : descriptor.getAsJsonObject("arguments").getAsJsonArray(category)) {
            if (argument.isJsonPrimitive()) {
                command.add(expand(argument.getAsString(), variables));
            } else if (allowed(argument.getAsJsonObject())) {
                JsonElement value = argument.getAsJsonObject().get("value");
                if (value.isJsonArray()) {
                    for (JsonElement item : value.getAsJsonArray()) {
                        command.add(expand(item.getAsString(), variables));
                    }
                } else {
                    command.add(expand(value.getAsString(), variables));
                }
            }
        }
    }

    private static String expand(String argument, Map<String, String> variables) throws IOException {
        var matcher = java.util.regex.Pattern.compile("\\$\\{([^}]+)}").matcher(argument);
        StringBuilder expanded = new StringBuilder();
        while (matcher.find()) {
            String value = variables.get(matcher.group(1));
            if (value == null) {
                throw new IOException("Профиль Minecraft содержит неизвестный параметр запуска.");
            }
            matcher.appendReplacement(expanded, java.util.regex.Matcher.quoteReplacement(value));
        }
        return matcher.appendTail(expanded).toString();
    }

    private static boolean allowed(JsonObject entry) {
        if (!entry.has("rules")) {
            return true;
        }
        boolean result = false;
        for (JsonElement element : entry.getAsJsonArray("rules")) {
            JsonObject rule = element.getAsJsonObject();
            JsonObject os = rule.getAsJsonObject("os");
            if (os != null && (!matches(os, "name", PLATFORM) || !matches(os, "arch", System.getProperty("os.arch"))
                    || !matches(os, "version", System.getProperty("os.version")))) {
                continue;
            }
            if (rule.has("features") && rule.getAsJsonObject("features").asMap().values().stream()
                    .anyMatch(JsonElement::getAsBoolean)) {
                continue;
            }
            result = "allow".equals(rule.get("action").getAsString());
        }
        return result;
    }

    private static boolean matches(JsonObject rule, String key, String value) {
        return !rule.has(key) || java.util.regex.Pattern.compile(rule.get(key).getAsString()).matcher(value).find();
    }

    private static void installAll(List<Download> files, Consumer<String> progress) throws IOException, InterruptedException {
        ExecutorService workers = Executors.newFixedThreadPool(18);
        var completion = new ExecutorCompletionService<Void>(workers);
        try {
            for (Download file : files) {
                completion.submit(() -> {
                    install(file);
                    return null;
                });
            }
            for (int i = 1; i <= files.size(); i++) {
                completion.take().get();
                if (i == 1 || i % 20 == 0 || i == files.size()) {
                    progress.accept("Файлы игры: " + i + " из " + files.size());
                }
            }
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException("Не удалось подготовить файлы Minecraft.", e.getCause());
        } finally {
            workers.shutdownNow();
        }
    }

    private static void install(Download download) throws IOException, InterruptedException {
        if (verified(download.file(), download.hash(), download.algorithm())) {
            return;
        }
        Files.createDirectories(download.file().getParent());
        Path temporary = Files.createTempFile(download.file().getParent(), ".download-", ".tmp");
        try {
            for (int attempt = 1; ; attempt++) {
                try {
                    HttpResponse<InputStream> response = HTTP.send(request(download.url()), HttpResponse.BodyHandlers.ofInputStream());
                    try (InputStream input = response.body()) {
                        if (response.statusCode() != 200) {
                            throw status(download.url(), response.statusCode());
                        }
                        Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
                    }
                    if (!verified(temporary, download.hash(), download.algorithm())) {
                        throw new IOException("Контрольная сумма файла не совпала: " + download.file().getFileName());
                    }
                    replace(temporary, download.file());
                    return;
                } catch (IOException e) {
                    if (attempt == 3) {
                        throw new IOException("Не удалось загрузить " + download.file().getFileName() + ". " + e.getMessage(), e);
                    }
                    Thread.sleep(attempt * 500L);
                }
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void installMod(String resource, Path file) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), ".mod-", ".tmp");
        try (InputStream input = GameInstallation.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("В сборке отсутствует " + resource);
            }
            Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            if (Files.notExists(file) || Files.mismatch(temporary, file) != -1) {
                replace(temporary, file);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static boolean verified(Path file, String expected, String algorithm) throws IOException {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(expected);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpRequest request(String url) throws IOException {
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) || !DOWNLOAD_HOSTS.contains(uri.getHost()) || uri.getUserInfo() != null) {
            throw new IOException("В манифесте указан неизвестный сервер загрузки.");
        }
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(45)).GET().build();
    }

    private static String requestText(String url) throws IOException, InterruptedException {
        HttpResponse<String> response = HTTP.send(request(url), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw status(url, response.statusCode());
        }
        return response.body();
    }

    private static IOException status(String url, int status) {
        return new IOException(URI.create(url).getHost() + " вернул HTTP " + status + ".");
    }

    private static JsonObject fetchJson(String url) throws IOException, InterruptedException {
        return JsonParser.parseString(requestText(url)).getAsJsonObject();
    }

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static void replace(Path temporary, Path file) throws IOException {
        try {
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path under(Path directory, String relative) throws IOException {
        Path path = directory.resolve(relative).normalize();
        if (!path.startsWith(directory) || path.equals(directory)) {
            throw new IOException("Манифест содержит некорректный путь к файлу.");
        }
        return path;
    }

    private static String key(String[] coordinate) {
        return coordinate[0] + ":" + coordinate[1] + (coordinate.length > 3 ? ":" + coordinate[3] : "");
    }

    private static void add(Map<Path, Download> files, Download file) {
        files.putIfAbsent(file.file(), file);
    }

    private static boolean nativeForMachine(String classifier) {
        String arch = System.getProperty("os.arch");
        if (arch.equals("aarch64") || arch.equals("arm64")) {
            return classifier.endsWith("-arm64");
        }
        if (arch.equals("x86") || arch.equals("i386")) {
            return !classifier.endsWith("-arm64") && (!PLATFORM.equals("windows") || classifier.endsWith("-x86"));
        }
        return !classifier.endsWith("-arm64") && !classifier.endsWith("-x86") && !classifier.endsWith("-arm32");
    }

    private static String platform() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            return "windows";
        }
        return os.startsWith("mac") ? "osx" : "linux";
    }
}
