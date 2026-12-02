package xyz.dlz10.herstore;

import android.content.Context;
import android.util.Base64;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

final class ApiClient {
    static final String HOME = "https://herstore.pages.dev";
    private final TokenVault vault;
    private volatile JSONObject session;

    static class ApiException extends Exception {
        final String code;
        final int status;

        ApiException(String message, String code, int status) {
            super(message);
            this.code = code;
            this.status = status;
        }
    }

    ApiClient(Context c) {
        vault = new TokenVault(c);
        try {
            String raw = vault.get("session");
            session = raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
        } catch (Exception ignored) {
            session = new JSONObject();
        }
    }

    boolean loggedIn() {
        return session.optString("accessToken").startsWith("HS1.");
    }

    JSONObject user() {
        JSONObject current = session;
        JSONObject u = current.optJSONObject("user");
        return u == null ? new JSONObject() : u;
    }

    String sessionId() {
        return session.optString("sessionId");
    }

    synchronized void save(JSONObject data) throws Exception {
        vault.put("session", data.toString());
        session = data;
    }

    synchronized void updateUser(JSONObject userObj) {
        if (!loggedIn() || userObj == null) return;
        try {
            JSONObject next = new JSONObject(session.toString());
            next.put("user", userObj);
            save(next);
        } catch (Exception ignored) {
        }
    }

    void clear() {
        session = new JSONObject();
        vault.remove("session");
        vault.remove("flow");
    }

    static String random() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    static String challenge(String input) throws Exception {
        return Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.US_ASCII)),
                Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING
        );
    }

    void saveFlow(JSONObject flow) throws Exception {
        vault.put("flow", flow.toString());
    }

    JSONObject flow() {
        try {
            return new JSONObject(vault.get("flow"));
        } catch (Exception ignored) {
            return new JSONObject();
        }
    }

    void clearFlow() {
        vault.remove("flow");
    }

    JSONObject call(String path, JSONObject body, boolean authenticated) throws Exception {
        if (authenticated && session.optLong("expiresAt") < System.currentTimeMillis() + 30000) {
            refresh();
        }
        try {
            return perform(path, body, authenticated ? session.optString("accessToken") : null);
        } catch (ApiException error) {
            if (authenticated && error.status == 401) {
                refresh();
                return perform(path, body, session.optString("accessToken"));
            }
            throw error;
        }
    }

    private synchronized void refresh() throws Exception {
        if (session.optLong("expiresAt") >= System.currentTimeMillis() + 30000 && loggedIn()) return;
        if (session.optString("refreshToken").isEmpty()) {
            throw new ApiException("Войдите через браузер", "LOGIN", 401);
        }
        JSONObject result;
        try {
            result = perform("/api/app-auth",
                    new JSONObject().put("action", "refresh").put("refreshToken", session.getString("refreshToken")),
                    null);
        } catch (ApiException error) {
            if (error.status == 401) clear();
            throw error;
        }
        JSONObject next = new JSONObject(session.toString());
        next.put("accessToken", result.getString("accessToken"))
                .put("refreshToken", result.getString("refreshToken"))
                .put("expiresAt", result.getLong("expiresAt"));
        save(next);
    }

    private JSONObject perform(String path, JSONObject body, String token) throws Exception {
        if (!path.startsWith("/api/")) throw new Exception("Некорректный адрес API");
        HttpURLConnection c = (HttpURLConnection) new URL(HOME + path).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Cache-Control", "no-store");
            if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = c.getResponseCode();
            InputStream stream = status >= 400 ? c.getErrorStream() : c.getInputStream();
            if (stream == null) throw new Exception("Сервер недоступен (" + status + ")");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = stream) {
                byte[] b = new byte[8192];
                int n;
                while ((n = input.read(b)) != -1) {
                    bytes.write(b, 0, n);
                    if (bytes.size() > 3500000) throw new Exception("Слишком большой ответ");
                }
            }
            JSONObject data = new JSONObject(bytes.toString("UTF-8"));
            if (status >= 400 || !data.optBoolean("ok")) {
                throw new ApiException(data.optString("error", "Ошибка запроса"), data.optString("code"), status);
            }
            return data;
        } finally {
            c.disconnect();
        }
    }
}
