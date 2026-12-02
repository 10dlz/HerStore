package xyz.dlz10.herstore;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

final class ApkDownloads {
    interface Progress {
        void update(int percent, long received, long total, String text);
    }

    private static boolean allowedHost(String host) {
        return "github.com".equals(host)
                || "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host)
                || "herstore.pages.dev".equals(host)
                || "hermax-app.web.app".equals(host)
                || "hermax-app.firebaseapp.com".equals(host)
                || "hermax-dihz.vercel.app".equals(host);
    }

    static File findVerified(Context context, String id, String sha256) {
        if (id == null || !id.matches("[a-z0-9_]+") || sha256 == null || !sha256.matches("[a-fA-F0-9]{64}")) {
            return null;
        }
        File root = new File(context.getFilesDir(), "verified");
        File candidate = new File(root, id + "-" + sha256.substring(0, 12).toLowerCase(Locale.US) + ".apk");
        if (!candidate.isFile() || candidate.length() < 1024) return null;
        try {
            if (hashFile(candidate).equalsIgnoreCase(sha256)) return candidate;
            candidate.delete();
        } catch (Exception ignored) {
        }
        return null;
    }

    static List<File> listVerified(Context context) {
        List<File> result = new ArrayList<>();
        File root = new File(context.getFilesDir(), "verified");
        File[] files = root.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.getName().endsWith(".apk")) result.add(f);
            }
        }
        return result;
    }

    static long clearVerified(Context context) {
        long freed = 0;
        File root = new File(context.getFilesDir(), "verified");
        File[] files = root.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile()) {
                    freed += f.length();
                    f.delete();
                }
            }
        }
        return freed;
    }

    static File fetch(Context context, JSONObject app, boolean preferMirror, AtomicBoolean cancelled, Progress progress) throws Exception {
        String expected = app.optString("sha256").trim();
        if (!expected.matches("[a-fA-F0-9]{64}")) {
            throw new Exception("Издатель не опубликовал SHA-256. Проверенная установка недоступна.");
        }
        String id = app.optString("id");
        if (!id.matches("[a-z0-9_]+")) throw new Exception("Некорректное приложение");

        File cached = findVerified(context, id, expected);
        if (cached != null) {
            progress.update(100, cached.length(), cached.length(), "Файл уже проверен по SHA-256");
            return cached;
        }

        List<String> urls = new ArrayList<>();
        String primary = app.optString("apkUrl").trim();
        String mirror = app.optString("mirrorUrl").trim();
        if (preferMirror && !mirror.isEmpty()) {
            urls.add(mirror);
            if (!primary.isEmpty()) urls.add(primary);
        } else {
            if (!primary.isEmpty()) urls.add(primary);
            if (!mirror.isEmpty() && !mirror.equals(primary)) urls.add(mirror);
        }
        if (urls.isEmpty()) throw new Exception("Ссылка на загрузку отсутствует");

        Exception lastError = null;
        for (int idx = 0; idx < urls.size(); idx++) {
            if (cancelled != null && cancelled.get()) throw new Exception("Загрузка отменена");
            try {
                if (idx > 0) progress.update(0, 0, 0, "Пробуем зеркало загрузки…");
                return fetchUrl(context, id, urls.get(idx), expected, cancelled, progress);
            } catch (Exception e) {
                lastError = e;
                if (cancelled != null && cancelled.get()) throw e;
            }
        }
        throw lastError != null ? lastError : new Exception("Не удалось скачать APK");
    }

    private static File fetchUrl(Context context, String id, String rawUrl, String expected, AtomicBoolean cancelled, Progress progress) throws Exception {
        File root = new File(context.getFilesDir(), "verified");
        if (!root.isDirectory() && !root.mkdirs()) throw new Exception("Не удалось создать папку загрузки");

        String tag = expected.substring(0, 12).toLowerCase(Locale.US);
        File file = new File(root, id + "-" + tag + ".apk");
        File partial = new File(root, file.getName() + ".part");
        HttpURLConnection connection = null;
        boolean complete = false;
        try {
            URL url = new URL(rawUrl);
            for (int hop = 0; hop < 8; hop++) {
                if (!"https".equals(url.getProtocol())) throw new Exception("Небезопасная ссылка");
                String host = url.getHost();
                if (!allowedHost(host)) throw new Exception("Источник загрузки не разрешён: " + host);
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(false);
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    connection.disconnect();
                    connection = null;
                    if (location == null || location.isEmpty()) throw new Exception("Пустое перенаправление");
                    url = new URL(url, location);
                    continue;
                }
                if (status != 200) throw new Exception("Сервер загрузки вернул " + status);
                break;
            }
            if (connection == null || connection.getResponseCode() != 200) {
                throw new Exception("Слишком много перенаправлений");
            }
            long total = connection.getContentLengthLong(), received = 0, lastUi = 0;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = connection.getInputStream(); OutputStream out = new FileOutputStream(partial)) {
                byte[] bytes = new byte[65536];
                int n;
                while ((n = input.read(bytes)) != -1) {
                    if (cancelled != null && cancelled.get()) throw new Exception("Загрузка отменена");
                    received += n;
                    if (received > 900L * 1024 * 1024) throw new Exception("Превышен размер загрузки");
                    digest.update(bytes, 0, n);
                    out.write(bytes, 0, n);
                    long now = System.currentTimeMillis();
                    if (now - lastUi > 160) {
                        lastUi = now;
                        int pct = total > 0 ? (int) Math.min(99, (received * 100L) / total) : 0;
                        String mb = String.format(Locale.US, "%.1f МБ", received / 1048576.0);
                        String totMb = total > 0 ? String.format(Locale.US, " / %.1f МБ", total / 1048576.0) : "";
                        progress.update(pct, received, total, mb + totMb);
                    }
                }
            }
            progress.update(99, received, total, "Проверяем SHA-256…");
            String actual = hex(digest.digest());
            if (!actual.equalsIgnoreCase(expected)) {
                throw new Exception("SHA-256 не совпал. Установка отменена.");
            }
            if (file.exists()) file.delete();
            if (!partial.renameTo(file)) throw new Exception("Не удалось сохранить APK");
            complete = true;
            progress.update(100, received, total, "Проверено по SHA-256 · готово к установке");
            return file;
        } finally {
            if (connection != null) connection.disconnect();
            if (!complete && partial.getParentFile().equals(root)) partial.delete();
        }
    }

    private static String hashFile(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) d.update(buf, 0, n);
        }
        return hex(d.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
