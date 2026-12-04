package ru.neonpaws.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

final class Prism {
    private static final String INSTANCE_ID = "neon-paws-1.21.1";
    private static final String API_FILE = "fabric-api-0.115.6+1.21.1.jar";
    private static final String MARKER = ".neon-paws-instance";
    private static final Path HOME = Path.of(System.getProperty("user.home"));
    private static final String SYSTEM = System.getProperty("os.name").toLowerCase(Locale.ROOT);
    private static final String FLATPAK = "org.prismlauncher.PrismLauncher";
    private static final String COMPONENTS = """
            {
              "formatVersion": 1,
              "components": [
                {"uid": "net.minecraft", "version": "1.21.1", "important": true},
                {"uid": "net.fabricmc.fabric-loader", "version": "0.16.14"}
              ]
            }
            """;
    private static final String INSTANCE_CONFIG = """
            InstanceType=OneSix
            name=Neon Paws
            iconKey=fabric
            ManagedPack=false
            """;

    private final List<String> command;
    private final Path data;

    private Prism(List<String> command, Path data) {
        this.command = command;
        this.data = data.toAbsolutePath().normalize();
    }

    static Prism locate(String customProgram, String customData) throws IOException {
        List<String> command = customProgram.isBlank() ? defaultCommand() : customCommand(Path.of(customProgram));
        Path data = customData.isBlank() ? dataRoot(command) : Path.of(customData);
        return new Prism(command, data);
    }

    Path dataPath() {
        return data;
    }

    void start(boolean launchGame) throws IOException {
        Files.createDirectories(data);
        if (launchGame) {
            prepare();
        }
        List<String> args = new ArrayList<>(command);
        args.addAll(List.of("--dir", data.toString()));
        if (launchGame) {
            args.addAll(List.of("--launch", INSTANCE_ID));
        }
        new ProcessBuilder(args).directory(data.toFile()).inheritIO().start();
    }

    Path prepare() throws IOException {
        Path instances = instanceDirectory();
        Files.createDirectories(instances);
        Path instance = instances.resolve(INSTANCE_ID);
        Path lockPath = data.resolve(".neon-paws.lock");
        try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = channel.tryLock()) {
            if (lock == null) {
                throw new IOException("Подождите, пока другое окно Neon Paws закончит установку.");
            }
            if (Files.notExists(instance)) {
                installNew(instances, instance);
            } else if (Files.isRegularFile(instance.resolve(MARKER))) {
                installMods(instance.resolve(".minecraft/mods"));
            } else {
                throw new IOException("В Prism уже есть другой профиль с папкой " + INSTANCE_ID + ".");
            }
        } catch (OverlappingFileLockException e) {
            throw new IOException("Подождите, пока другое окно Neon Paws закончит установку.", e);
        }
        return instance;
    }

    private Path instanceDirectory() throws IOException {
        Path config = data.resolve("prismlauncher.cfg");
        if (Files.isRegularFile(config)) {
            for (String line : Files.readAllLines(config)) {
                if (line.startsWith("InstanceDir=")) {
                    String value = line.substring("InstanceDir=".length()).strip();
                    if (!value.isEmpty()) {
                        if (value.startsWith("\"") && value.endsWith("\"")) {
                            value = value.substring(1, value.length() - 1);
                        }
                        if (SYSTEM.contains("win")) {
                            value = value.replace("\\\\", "\\");
                        }
                        return data.resolve(value).normalize();
                    }
                }
            }
        }
        return data.resolve("instances");
    }

    private static void installNew(Path instances, Path instance) throws IOException {
        Path staging = Files.createTempDirectory(instances, ".neon-paws-");
        try {
            Files.writeString(staging.resolve("instance.cfg"), INSTANCE_CONFIG);
            Files.writeString(staging.resolve("mmc-pack.json"), COMPONENTS);
            Files.writeString(staging.resolve(MARKER), "Neon Paws\n");
            installMods(staging.resolve(".minecraft/mods"));
            move(staging, instance);
        } finally {
            if (Files.exists(staging)) {
                try (Stream<Path> paths = Files.walk(staging)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    private static void installMods(Path mods) throws IOException {
        Files.createDirectories(mods);
        installResource("/neon-paws-mod.jar", mods.resolve("neon-paws.jar"));
        try (Stream<Path> existing = Files.list(mods)) {
            boolean hasApi = existing.anyMatch(path -> Files.isRegularFile(path)
                    && path.getFileName().toString().startsWith("fabric-api-")
                    && path.getFileName().toString().endsWith(".jar"));
            if (!hasApi) {
                installResource("/" + API_FILE, mods.resolve(API_FILE));
            }
        }
    }

    private static void installResource(String resource, Path target) throws IOException {
        Path staged = Files.createTempFile(target.getParent(), ".neon-paws-", ".tmp");
        try (InputStream source = Prism.class.getResourceAsStream(resource)) {
            if (source == null) {
                throw new IOException("Файл отсутствует в сборке лаунчера: " + resource);
            }
            Files.copy(source, staged, StandardCopyOption.REPLACE_EXISTING);
            if (Files.notExists(target) || Files.mismatch(staged, target) != -1) {
                move(staged, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static void move(Path source, Path target, StandardCopyOption... options) throws IOException {
        StandardCopyOption[] atomic = Arrays.copyOf(options, options.length + 1);
        atomic[options.length] = StandardCopyOption.ATOMIC_MOVE;
        try {
            Files.move(source, target, atomic);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, options);
        }
    }

    private static List<String> defaultCommand() throws IOException {
        if (SYSTEM.contains("win")) {
            for (String variable : List.of("ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA")) {
                String base = System.getenv(variable);
                if (base != null) {
                    for (String suffix : List.of("PrismLauncher", "Prism Launcher", "Programs/PrismLauncher")) {
                        Path candidate = Path.of(base, suffix, "prismlauncher.exe");
                        if (Files.isRegularFile(candidate)) {
                            return List.of(candidate.toString());
                        }
                    }
                }
            }
            Path scoop = HOME.resolve("scoop/apps/prismlauncher/current/prismlauncher.exe");
            if (Files.isRegularFile(scoop)) {
                return List.of(scoop.toString());
            }
        } else if (SYSTEM.contains("mac")) {
            for (Path applications : List.of(Path.of("/Applications"), HOME.resolve("Applications"))) {
                for (String name : List.of("Prism Launcher.app", "PrismLauncher.app")) {
                    Path app = applications.resolve(name);
                    if (Files.isDirectory(app)) {
                        return customCommand(app);
                    }
                }
            }
        }
        Path onPath = findOnPath(SYSTEM.contains("win") ? "prismlauncher.exe" : "prismlauncher");
        if (onPath != null) {
            return List.of(onPath.toString());
        }
        Path flatpak = findOnPath("flatpak");
        if (flatpak != null && isFlatpakInstalled(flatpak)) {
            return List.of(flatpak.toString(), "run", FLATPAK);
        }
        throw new IOException("Prism Launcher не найден. Установите его или укажите файл в настройках.");
    }

    private static List<String> customCommand(Path path) throws IOException {
        Path program = path.toAbsolutePath().normalize();
        if (SYSTEM.contains("mac") && program.toString().endsWith(".app") && Files.isDirectory(program)) {
            return List.of("/usr/bin/open", "-na", program.toString(), "--args");
        }
        if (!Files.isRegularFile(program) || !Files.isExecutable(program)) {
            throw new IOException("Файл Prism Launcher недоступен для запуска: " + program);
        }
        return List.of(program.toString());
    }

    private static Path dataRoot(List<String> command) {
        if (command.contains(FLATPAK)) {
            return HOME.resolve(".var/app/" + FLATPAK + "/data/PrismLauncher");
        }
        Path besideProgram = Path.of(command.getFirst()).getParent();
        if (besideProgram != null && Files.isRegularFile(besideProgram.resolve("portable.txt"))) {
            return besideProgram;
        }
        if (SYSTEM.contains("win")) {
            if (command.getFirst().toLowerCase(Locale.ROOT).contains("scoop")) {
                return HOME.resolve("scoop/persist/prismlauncher");
            }
            return envPath("APPDATA", HOME.resolve("AppData/Roaming")).resolve("PrismLauncher");
        }
        if (SYSTEM.contains("mac")) {
            return HOME.resolve("Library/Application Support/PrismLauncher");
        }
        return envPath("XDG_DATA_HOME", HOME.resolve(".local/share")).resolve("PrismLauncher");
    }

    private static Path envPath(String variable, Path fallback) {
        String value = System.getenv(variable);
        return value == null || value.isBlank() ? fallback : Path.of(value);
    }

    private static Path findOnPath(String name) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            if (!dir.isBlank()) {
                Path file = Path.of(dir, name);
                if (Files.isRegularFile(file) && Files.isExecutable(file)) {
                    return file.toAbsolutePath();
                }
            }
        }
        return null;
    }

    private static boolean isFlatpakInstalled(Path flatpak) {
        try {
            Process process = new ProcessBuilder(flatpak.toString(), "info", FLATPAK)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(4, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
