package com.pawboard.keyboard.update;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Blocking I/O for AppUpdater's background executor. No Android or installer state. */
final class UpdateTransport {
    static final int CHECK_MS = 10_000;
    private static final int APK_MS = 180_000;
    private static final int MAX_JSON = 128 * 1024;
    private static final Pattern SHA = Pattern.compile("[0-9a-fA-F]{64}");

    interface Open { HttpURLConnection connect(URL url) throws IOException; }
    interface Progress { void report(long bytes, long total); }
    private interface Body<T> { T read(HttpURLConnection conn, long deadline) throws IOException; }

    private final Open open;
    UpdateTransport() { this(url -> (HttpURLConnection) url.openConnection()); }
    UpdateTransport(Open open) { this.open = open; }

    // invokeAll starts both requests together, preserves source order and cancels only unfinished work.
    static <T> List<T> parallel(List<Callable<T>> tasks, int timeoutMs, T timeout)
            throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            List<T> results = new ArrayList<>();
            for (Future<T> f : pool.invokeAll(tasks, timeoutMs, TimeUnit.MILLISECONDS)) {
                try {
                    results.add(f.get());
                } catch (CancellationException cancelled) {
                    results.add(timeout);
                } catch (ExecutionException failed) {
                    throw new IllegalStateException(failed.getCause());
                }
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    static boolean validSha(String value) {
        return value != null && SHA.matcher(value).matches();
    }

    static boolean matches(String expected, String actual) {
        return validSha(expected) && expected.equalsIgnoreCase(actual);
    }

    // Only mutate known public, unsigned endpoints. Never touch a signed redirect.
    static String freshUrl(String url, long now) {
        if (!url.startsWith("https://raw.githubusercontent.com/") &&
                !url.startsWith("https://drive.usercontent.google.com/download?id=")) return url;
        int hash = url.indexOf('#');
        String base = hash < 0 ? url : url.substring(0, hash);
        return base + (base.contains("?") ? "&" : "?") + "t=" + now + url.substring(base.length());
    }

    String manifest(String url) throws IOException {
        return get(url, false, (conn, deadline) -> {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    remaining(deadline);
                    if (bytes.size() + n > MAX_JSON) throw new IOException("Manifest quá lớn.");
                    bytes.write(buffer, 0, n);
                }
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        });
    }

    // The caller owns a unique temporary file and removes it on every failure.
    void apk(String url, File part, long size, String sha, Progress progress) throws IOException {
        if (!validSha(sha) || size < 0) throw new IOException("Metadata APK không hợp lệ.");
        get(url, true, (conn, deadline) -> {
            long length = conn.getContentLengthLong();
            if (size > 0 && length >= 0 && length != size) throw sizeError();
            long total = size > 0 ? size : length;
            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
            long count = 0;
            progress.report(0, total);
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(part, false)) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    remaining(deadline);
                    count += n;
                    if (total > 0 && count > total) throw sizeError();
                    out.write(buf, 0, n);
                    digest.update(buf, 0, n);
                    progress.report(count, total);
                }
            }
            if (total > 0 && count != total) throw sizeError();
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest.digest()) {
                hex.append(Character.forDigit((b & 255) >>> 4, 16));
                hex.append(Character.forDigit(b & 15, 16));
            }
            if (!matches(sha, hex.toString())) {
                throw new IOException("SHA-256 không khớp. Hãy kiểm tra lại phiên bản.");
            }
            return null;
        });
    }

    private static IOException sizeError() {
        return new IOException("Dung lượng APK không khớp. Hãy kiểm tra lại phiên bản.");
    }

    private static int remaining(long deadline) throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Đã hủy.");
        long ms = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (ms <= 0) throw new SocketTimeoutException("Quá thời gian cập nhật.");
        return (int) ms;
    }

    private static final class TransientHttp extends IOException {
        TransientHttp(int status) { super("HTTP " + status); }
    }

    private <T> T get(String url, boolean apk, Body<T> body) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(apk ? APK_MS : CHECK_MS);
        for (int attempt = 0; ; attempt++) {
            try {
                return request(new URL(freshUrl(url, System.currentTimeMillis())), apk, deadline, body);
            } catch (TransientHttp | SocketTimeoutException | SocketException | UnknownHostException e) {
                if (attempt != 0 || remaining(deadline) <= 300) throw e;
                try {
                    Thread.sleep(300);
                } catch (InterruptedException cancelled) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Đã hủy.");
                }
            }
        }
    }

    private <T> T request(URL url, boolean apk, long deadline, Body<T> body) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()) {
                throw new IOException("Chỉ hỗ trợ HTTPS.");
            }
            remaining(deadline);
            HttpURLConnection conn = open.connect(url);
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(Math.min(remaining(deadline), apk ? 10_000 : 2_500));
                conn.setReadTimeout(Math.min(remaining(deadline), apk ? 25_000 : 3_500));
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0");
                conn.setRequestProperty("Pragma", "no-cache");
                conn.setRequestProperty("User-Agent", "SolarBoard-Updater/1.0");
                if (apk) conn.setRequestProperty("Accept-Encoding", "identity");
                int code = conn.getResponseCode();
                remaining(deadline);
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) throw new IOException("Thiếu Location.");
                    url = new URL(url, location);
                    continue;
                }
                if ((code == 408 || code == 500 || code == 502 || code == 503 || code == 504)
                        && conn.getHeaderField("Retry-After") == null) throw new TransientHttp(code);
                if (code != 200) throw new IOException("HTTP " + code);
                String type = conn.getContentType();
                if (type != null && type.toLowerCase(java.util.Locale.ROOT).contains("text/html")) {
                    throw new IOException("Máy chủ trả về HTML. Kiểm tra quyền chia sẻ.");
                }
                T result = body.read(conn, deadline);
                remaining(deadline);
                return result;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Quá nhiều lần chuyển hướng HTTP.");
    }
}
