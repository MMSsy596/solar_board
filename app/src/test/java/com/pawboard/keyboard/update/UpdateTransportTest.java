package com.pawboard.keyboard.update;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class UpdateTransportTest {
    private static final String URL_TEXT = "https://example.test/update";
    private static final String ABC_SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private static void check(boolean result) {
        if (!result) throw new AssertionError();
    }

    private interface Action { void run() throws IOException; }
    private static void rejects(Action action) {
        try {
            action.run();
            throw new AssertionError("Expected refusal");
        } catch (IOException expected) {
            // Validation and network failures must not yield an installable result.
        }
    }

    private static class Reply extends HttpURLConnection {
        final byte[] bytes;
        boolean closed;
        String location, type, retryAfter;
        Reply(int code, String body) throws IOException {
            super(new URL(URL_TEXT));
            responseCode = code;
            bytes = body.getBytes(StandardCharsets.UTF_8);
        }
        @Override public void connect() {}
        @Override public void disconnect() { closed = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() throws IOException { return responseCode; }
        @Override public String getContentType() { return type; }
        @Override public long getContentLengthLong() { return bytes.length; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public String getHeaderField(String key) {
            if ("Location".equals(key)) return location;
            if ("Retry-After".equals(key)) return retryAfter;
            return null;
        }
    }

    @Test public void cacheKeysSeparateDriveAttemptsAndLeaveOtherHostsAlone() {
        String drive = "https://drive.usercontent.google.com/download?id=abc&export=download&confirm=t";
        check(UpdateTransport.freshUrl(drive, 1).equals(drive + "&t=1"));
        check(UpdateTransport.freshUrl(drive, 2).equals(drive + "&t=2"));
        String raw = "https://raw.githubusercontent.com/a/b/main/file.json";
        check(UpdateTransport.freshUrl(raw + "#test", 3).equals(raw + "?t=3#test"));
        String signed = "https://cdn.test/app?sig=raw.githubusercontent.com";
        check(UpdateTransport.freshUrl(signed, 4).equals(signed));
    }

    @Test public void unknownContentLengthStillEnforcesManifestSize() throws Exception {
        File part = File.createTempFile("test-update-", ".part");
        try {
            UpdateTransport t = new UpdateTransport(url -> new Reply(200, "abc") {
                @Override public long getContentLengthLong() { return -1; }
            });
            rejects(() -> t.apk(URL_TEXT, part, 2, ABC_SHA, (got, total) -> {}));
            rejects(() -> t.apk(URL_TEXT, part, 4, ABC_SHA, (got, total) -> {}));
            t.apk(URL_TEXT, part, 3, ABC_SHA, (got, total) -> check(total == 3));
        } finally {
            Files.deleteIfExists(part.toPath());
        }
    }

    @Test public void startsBothMirrorsAndKeepsSourceOrder() throws Exception {
        CountDownLatch both = new CountDownLatch(2);
        Callable<Integer> first = () -> {
            both.countDown();
            check(both.await(1, TimeUnit.SECONDS));
            return 22;
        };
        Callable<Integer> second = () -> { both.countDown(); return 25; };
        check(UpdateTransport.parallel(Arrays.asList(first, second), 2000, -1).equals(Arrays.asList(22, 25)));
    }

    @Test public void stalledPrimaryCannotDiscardCompletedMirror() throws Exception {
        CountDownLatch cancelled = new CountDownLatch(1);
        Callable<String> slow = () -> {
            try { Thread.sleep(30_000); return "late"; }
            finally { cancelled.countDown(); }
        };
        List<String> results = UpdateTransport.parallel(Arrays.asList(slow, () -> "fresh"), 500, "timeout");
        check(results.equals(Arrays.asList("timeout", "fresh")));
        check(cancelled.await(1, TimeUnit.SECONDS));
    }

    @Test public void retries503OnceAndRevalidatesCache() throws Exception {
        Reply first = new Reply(503, "");
        Reply second = new Reply(200, "{}");
        AtomicInteger calls = new AtomicInteger();
        UpdateTransport t = new UpdateTransport(url -> calls.getAndIncrement() == 0 ? first : second);
        check("{}".equals(t.manifest(URL_TEXT)));
        check(calls.get() == 2 && first.closed && second.closed);
        check(!second.getUseCaches() && !second.getInstanceFollowRedirects());
        check(second.getRequestProperty("Cache-Control").contains("no-store"));
        check(second.getConnectTimeout() == 2500 && second.getReadTimeout() == 3500);
    }

    @Test public void timeoutRetryIsBoundedAndDisconnects() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();
        UpdateTransport t = new UpdateTransport(url -> new Reply(200, "") {
            @Override public int getResponseCode() throws IOException {
                calls.incrementAndGet();
                throw new SocketTimeoutException();
            }
            @Override public void disconnect() { closes.incrementAndGet(); }
        });
        rejects(() -> t.manifest(URL_TEXT));
        check(calls.get() == 2 && closes.get() == 2);
    }

    @Test public void neverRetriesPermanentErrorsOrDowngrades() throws Exception {
        Reply downgrade = new Reply(302, "");
        downgrade.location = "http://example.test/plain";
        Reply html = new Reply(200, "not an apk");
        html.type = "text/html; charset=utf-8";
        Reply backoff = new Reply(503, "");
        backoff.retryAfter = "60";
        for (Reply reply : Arrays.asList(downgrade, html, backoff, new Reply(404, ""),
                new Reply(206, ""), new Reply(200, "x".repeat(131073)))) {
            AtomicInteger calls = new AtomicInteger();
            UpdateTransport t = new UpdateTransport(url -> { calls.incrementAndGet(); return reply; });
            rejects(() -> t.manifest(URL_TEXT));
            check(calls.get() == 1 && reply.closed);
        }
    }

    @Test public void followsRelativeRedirectWithoutChangingSignedQuery() throws Exception {
        Reply redirect = new Reply(307, "");
        redirect.location = "/final?signature=123";
        Reply ok = new Reply(200, "{}");
        UpdateTransport t = new UpdateTransport(url -> {
            if (url.getPath().equals("/update")) return redirect;
            check(url.toString().equals("https://example.test/final?signature=123"));
            return ok;
        });
        check(t.manifest(URL_TEXT).equals("{}") && redirect.closed && ok.closed);
    }

    @Test public void invalidHashOrSizeNeverTriggersBlindRedownload() throws Exception {
        File part = File.createTempFile("test-update-", ".part");
        try {
            AtomicInteger calls = new AtomicInteger();
            UpdateTransport t = new UpdateTransport(url -> { calls.incrementAndGet(); return new Reply(200, "abc"); });
            UpdateTransport.Progress p = (got, total) -> {};
            rejects(() -> t.apk(URL_TEXT, part, 3, "", p));
            check(calls.get() == 0);
            rejects(() -> t.apk(URL_TEXT, part, 3, "0".repeat(64), p));
            rejects(() -> t.apk(URL_TEXT, part, 4, ABC_SHA, p));
            check(calls.get() == 2);
            t.apk(URL_TEXT, part, 3, ABC_SHA, p);
            check(calls.get() == 3 && part.length() == 3);
        } finally {
            Files.deleteIfExists(part.toPath());
        }
    }

    @Test public void retryRestartsPartialTransferAndDigest() throws Exception {
        File part = File.createTempFile("test-update-", ".part");
        try {
            Reply broken = new Reply(200, "xyz") {
                @Override public InputStream getInputStream() {
                    return new InputStream() {
                        int position;
                        @Override public int read() throws IOException {
                            if (position++ == 0) return 'x';
                            throw new SocketTimeoutException();
                        }
                    };
                }
            };
            Reply good = new Reply(200, "abc");
            AtomicInteger calls = new AtomicInteger();
            UpdateTransport t = new UpdateTransport(url -> calls.getAndIncrement() == 0 ? broken : good);
            t.apk(URL_TEXT, part, 3, ABC_SHA, (got, total) -> {});
            check(calls.get() == 2 && broken.closed && good.closed);
            check(Arrays.equals(Files.readAllBytes(part.toPath()), good.bytes));
        } finally {
            Files.deleteIfExists(part.toPath());
        }
    }
}
