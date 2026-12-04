package ru.neonpaws.launcher;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class MicrosoftLogin {
    private static final String MICROSOFT = "https://login.microsoftonline.com/consumers/oauth2/v2.0/";
    private static final String MINECRAFT = "https://api.minecraftservices.com/";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private static final Set<String> DEVICE_HOSTS = Set.of("microsoft.com", "www.microsoft.com", "aka.ms",
            "login.microsoftonline.com", "login.live.com");

    record DeviceCode(URI verification, String code) { }

    record Session(String name, String uuid, String accessToken, String xuid, Instant expires) {
        boolean valid() {
            return expires.isAfter(Instant.now().plusSeconds(120));
        }

        @Override
        public String toString() {
            return name;
        }
    }

    Session signIn(String clientId, Consumer<DeviceCode> showCode) throws IOException, InterruptedException {
        JsonObject device = form(MICROSOFT + "devicecode", Map.of("client_id", clientId, "scope", "XboxLive.signin"))
                .requireSuccess("Microsoft не принял Client ID. Проверь публичную регистрацию приложения.");
        URI verification = URI.create(text(device, "verification_uri"));
        if (!"https".equals(verification.getScheme()) || !DEVICE_HOSTS.contains(verification.getHost())
                || verification.getUserInfo() != null) {
            throw new IOException("Microsoft вернул неизвестный адрес страницы входа.");
        }
        showCode.accept(new DeviceCode(verification, text(device, "user_code")));
        String microsoftToken = waitForToken(device, clientId);

        JsonObject properties = object(Map.of("AuthMethod", "RPS", "SiteName", "user.auth.xboxlive.com",
                "RpsTicket", "d=" + microsoftToken));
        JsonObject xbox = sendJson("https://user.auth.xboxlive.com/user/authenticate",
                xboxRequest(properties, "http://auth.xboxlive.com"))
                .requireSuccess("Xbox Live не подтвердил аккаунт Microsoft.");
        JsonArray tokens = new JsonArray();
        tokens.add(text(xbox, "Token"));
        JsonObject authorization = object(Map.of("SandboxId", "RETAIL"));
        authorization.add("UserTokens", tokens);
        Reply xboxReply = sendJson("https://xsts.auth.xboxlive.com/xsts/authorize",
                xboxRequest(authorization, "rp://api.minecraftservices.com/"));
        if (xboxReply.status() == 401) {
            throw new IOException("Xbox не разрешил вход. Проверь профиль Xbox и семейные настройки аккаунта.");
        }
        JsonObject xsts = xboxReply.requireSuccess("Не удалось подтвердить сессию Xbox.");
        JsonObject xui = xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject();
        String identity = "XBL3.0 x=" + text(xui, "uhs") + ";" + text(xsts, "Token");
        Reply exchange = sendJson(MINECRAFT + "authentication/login_with_xbox", object(Map.of("identityToken", identity)));
        if (exchange.status() == 403) {
            throw new IOException("Minecraft API отклонил приложение. Проверь, что Mojang одобрил этот Client ID.");
        }
        JsonObject minecraft = exchange.requireSuccess("Minecraft не принял сессию Xbox.");
        String minecraftToken = text(minecraft, "access_token");
        JsonObject ownership = get(MINECRAFT + "entitlements/mcstore", minecraftToken)
                .requireSuccess("Minecraft не смог проверить доступ к Java Edition.");
        JsonArray items = ownership.getAsJsonArray("items");
        if (items == null || items.isEmpty()) {
            throw new IOException("В этом аккаунте не найден доступ к Minecraft Java Edition.");
        }
        Reply profile = get(MINECRAFT + "minecraft/profile", minecraftToken);
        if (profile.status() == 404) {
            throw new IOException("У аккаунта нет профиля Minecraft Java Edition.");
        }
        JsonObject data = profile.requireSuccess("Не удалось получить профиль Minecraft Java Edition.");
        String xuid = xui.has("xid") ? text(xui, "xid") : "";
        return new Session(text(data, "name"), text(data, "id"), minecraftToken, xuid,
                Instant.now().plusSeconds(minecraft.get("expires_in").getAsLong()));
    }

    private static String waitForToken(JsonObject device, String clientId) throws IOException, InterruptedException {
        Duration lifetime = Duration.ofSeconds(device.get("expires_in").getAsLong());
        long deadline = System.nanoTime() + lifetime.toNanos();
        long interval = device.has("interval") ? device.get("interval").getAsLong() : 5;
        while (System.nanoTime() < deadline) {
            Thread.sleep(Duration.ofSeconds(interval));
            if (System.nanoTime() >= deadline) {
                break;
            }
            Reply token = form(MICROSOFT + "token", Map.of("client_id", clientId,
                    "grant_type", "urn:ietf:params:oauth:grant-type:device_code", "device_code", text(device, "device_code")));
            if (token.status() == 200) {
                return text(token.data(), "access_token");
            }
            String error = token.data().has("error") ? text(token.data(), "error") : "";
            if (error.equals("authorization_pending")) {
                continue;
            }
            if (error.equals("slow_down") || token.status() == 429) {
                interval += 5;
                continue;
            }
            if (error.equals("expired_token")) {
                break;
            }
            throw new IOException(error.equals("authorization_declined")
                    ? "Вход в аккаунт отменён." : "Microsoft не завершил вход. Проверь настройки публичного клиента.");
        }
        throw new IOException("Срок действия кода входа истёк. Запроси новый код.");
    }

    private static JsonObject xboxRequest(JsonObject properties, String party) {
        JsonObject json = object(Map.of("RelyingParty", party, "TokenType", "JWT"));
        json.add("Properties", properties);
        return json;
    }

    private static JsonObject object(Map<String, String> values) {
        JsonObject json = new JsonObject();
        values.forEach(json::addProperty);
        return json;
    }

    private static String text(JsonObject object, String name) throws IOException {
        JsonElement element = object.get(name);
        if (element == null || !element.isJsonPrimitive()) {
            throw new IOException("Служба входа вернула неполный ответ.");
        }
        return element.getAsString();
    }

    private record Reply(int status, JsonObject data) {
        JsonObject requireSuccess(String message) throws IOException {
            if (status != 200) {
                throw new IOException(message + " (HTTP " + status + ")");
            }
            return data;
        }
    }

    private static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(25)).header("Accept", "application/json");
    }

    private static Reply get(String url, String accessToken) throws IOException, InterruptedException {
        return send(request(url).header("Authorization", "Bearer " + accessToken).GET().build());
    }

    private static Reply form(String url, Map<String, String> parameters) throws IOException, InterruptedException {
        String body = parameters.entrySet().stream()
                .map(item -> item.getKey() + "=" + URLEncoder.encode(item.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return send(request(url).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    private static Reply sendJson(String url, JsonObject payload) throws IOException, InterruptedException {
        return send(request(url).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build());
    }

    private static Reply send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        JsonObject body;
        try {
            body = JsonParser.parseString(response.body()).getAsJsonObject();
        } catch (RuntimeException e) {
            if (response.statusCode() == 200) {
                throw new IOException("Служба входа вернула неизвестный формат ответа.");
            }
            body = new JsonObject();
        }
        return new Reply(response.statusCode(), body);
    }
}
