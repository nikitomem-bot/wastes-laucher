package com.wastes.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Вся «работа» лаунчера: ставит Fabric, Fabric API и твой мод в папку Minecraft.
 * Сама игра запускается через официальный лаунчер Mojang, поэтому вход в аккаунт
 * делаешь там, а здесь никаких паролей и токенов нет.
 */
public final class Installer {

    /** Куда писать сообщения и прогресс (реализует окно). */
    public interface Log {
        void log(String message);

        void progress(double value); // от 0 до 1, отрицательное значение = «неопределённо»
    }

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    // ---------- Пути ----------

    /** Стандартная папка Minecraft для текущей системы. */
    public static Path defaultMinecraftDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String home = System.getProperty("user.home");
        if (os.contains("win")) {
            String appdata = System.getenv("APPDATA");
            return Paths.get(appdata != null ? appdata : home + "\\AppData\\Roaming", ".minecraft");
        }
        if (os.contains("mac")) {
            return Paths.get(home, "Library", "Application Support", "minecraft");
        }
        return Paths.get(home, ".minecraft");
    }

    /** Ищет в «Загрузках» свежий jar мода (без -sources). */
    public static Path findModJar() {
        Path downloads = Paths.get(System.getProperty("user.home"), "Downloads");
        Path best = null;
        long bestTime = -1;
        if (!Files.isDirectory(downloads)) return null;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(downloads, "wastesvisuals-*.jar")) {
            for (Path p : ds) {
                String n = p.getFileName().toString();
                if (n.contains("sources")) continue;
                long t = Files.getLastModifiedTime(p).toMillis();
                if (t > bestTime) {
                    best = p;
                    bestTime = t;
                }
            }
        } catch (IOException ignored) { }
        return best;
    }

    // ---------- Сеть ----------

    private String get(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "WastesLauncher/1.0")
                .timeout(Duration.ofSeconds(30))
                .GET().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() / 100 != 2) {
            throw new IOException("Сервер ответил " + resp.statusCode() + " на " + url);
        }
        return resp.body();
    }

    private void download(String url, Path target, Log log) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "WastesLauncher/1.0")
                .GET().build();
        HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() / 100 != 2) {
            throw new IOException("Не удалось скачать (" + resp.statusCode() + "): " + url);
        }
        long total = resp.headers().firstValueAsLong("Content-Length").orElse(-1);
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        try (InputStream in = resp.body(); var out = Files.newOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            long done = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                log.progress(total > 0 ? done / (double) total : -1);
            }
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    // ---------- Разбор ответов (без внешних библиотек) ----------

    /** Ссылка на самый свежий стабильный установщик Fabric из ответа meta.fabricmc.net. */
    static String parseInstallerUrl(String json) {
        Matcher m = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"stable\"\\s*:\\s*true").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    /** Ссылка и имя файла Fabric API из ответа Modrinth. Возвращает {url, filename} или null. */
    static String[] parseModrinthFile(String json) {
        Matcher m = Pattern.compile(
                "\"url\"\\s*:\\s*\"(https://cdn\\.modrinth\\.com/[^\"]+\\.jar)\"\\s*,\\s*\"filename\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(json);
        return m.find() ? new String[]{m.group(1), m.group(2)} : null;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    // ---------- Шаги установки ----------

    /** Шаг 1: ставит Fabric Loader для нужной версии Minecraft (через официальный установщик Fabric). */
    public void installFabric(Path mcDir, String mcVersion, Log log) throws Exception {
        log.log("Ищу последнюю версию установщика Fabric...");
        String url = parseInstallerUrl(get("https://meta.fabricmc.net/v2/versions/installer"));
        if (url == null) throw new IOException("Не нашёл установщик Fabric в ответе сервера");
        Path jar = Files.createTempFile("fabric-installer", ".jar");
        log.log("Скачиваю установщик: " + url);
        download(url, jar, log);

        // Запускаем установщик той же Java, в которой работает лаунчер
        String java = ProcessHandle.current().info().command().orElse("java");
        log.log("Запускаю установку Fabric для Minecraft " + mcVersion + "...");
        log.progress(-1);
        Files.createDirectories(mcDir);
        ProcessBuilder pb = new ProcessBuilder(java, "-jar", jar.toString(), "client",
                "-dir", mcDir.toString(), "-mcversion", mcVersion);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) log.log("  " + line);
        }
        int code = p.waitFor();
        Files.deleteIfExists(jar);
        if (code != 0) throw new IOException("Установщик Fabric завершился с ошибкой (код " + code + ")");
        log.progress(1);
        log.log("Fabric установлен. В лаунчере Minecraft появится профиль fabric-loader-" + mcVersion);
    }

    /** Шаг 2: скачивает Fabric API для этой версии с Modrinth в папку mods. */
    public void installFabricApi(Path mcDir, String mcVersion, Log log) throws Exception {
        log.log("Ищу Fabric API для " + mcVersion + " на Modrinth...");
        String api = "https://api.modrinth.com/v2/project/fabric-api/version?loaders=" + enc("[\"fabric\"]")
                + "&game_versions=" + enc("[\"" + mcVersion + "\"]");
        String[] file = parseModrinthFile(get(api));
        if (file == null) throw new IOException("Fabric API для " + mcVersion + " на Modrinth не найден");
        Path mods = mcDir.resolve("mods");
        Files.createDirectories(mods);
        removeOld(mods, "fabric-api-*.jar", log);
        Path target = mods.resolve(file[1]);
        log.log("Скачиваю " + file[1]);
        download(file[0], target, log);
        log.log("Fabric API установлен: " + target.getFileName());
    }

    /** Шаг 3: копирует jar мода в папку mods, убирая старые версии. */
    public void installMod(Path mcDir, Path modJar, Log log) throws Exception {
        if (modJar == null || !Files.isRegularFile(modJar)) {
            throw new IOException("Выбери jar мода (файл wastesvisuals-1.0.0.jar, не -sources)");
        }
        Path mods = mcDir.resolve("mods");
        Files.createDirectories(mods);
        removeOld(mods, "wastesvisuals-*.jar", log);
        removeOld(mods, "visualsmod-*.jar", log);
        Path target = mods.resolve(modJar.getFileName());
        Files.copy(modJar, target, StandardCopyOption.REPLACE_EXISTING);
        log.progress(1);
        log.log("Мод установлен: " + target);
    }

    private void removeOld(Path dir, String glob, Log log) throws IOException {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, glob)) {
            for (Path old : ds) {
                Files.deleteIfExists(old);
                log.log("Удалил старый файл: " + old.getFileName());
            }
        }
    }

    /** Шаг 4: открывает официальный лаунчер Minecraft. Выбери в нём профиль fabric-loader. */
    public void openOfficialLauncher(Log log) {
        String os = System.getProperty("os.name", "").toLowerCase();
        try {
            if (os.contains("win")) {
                String[] exes = {
                        "C:\\Program Files (x86)\\Minecraft Launcher\\MinecraftLauncher.exe",
                        "C:\\Program Files\\Minecraft Launcher\\MinecraftLauncher.exe"};
                for (String e : exes) {
                    if (Files.exists(Paths.get(e))) {
                        new ProcessBuilder(e).start();
                        log.log("Открыл Minecraft Launcher.");
                        return;
                    }
                }
                // Версия из Microsoft Store
                new ProcessBuilder("explorer.exe", "shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft").start();
                log.log("Пробую открыть Minecraft Launcher из Microsoft Store...");
            } else {
                log.log("Открой официальный лаунчер Minecraft вручную.");
            }
        } catch (IOException e) {
            log.log("Не получилось открыть лаунчер сам: " + e.getMessage() + ". Открой его вручную.");
        }
    }
}
