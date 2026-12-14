package com.glassprolauncher.web;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The phone page's server, key gate, upload limits and backups. */
public class WebTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    // ---------------------------------------------------------------- request parsing

    private static HttpServer.Request head(String raw) throws Exception {
        return HttpServer.readHead(new ByteArrayInputStream(raw.getBytes(StandardCharsets.ISO_8859_1)));
    }

    private static int status(String raw) {
        try {
            head(raw);
            return 0;
        } catch (HttpServer.BadRequest e) {
            return e.status;
        } catch (Exception e) {
            return -1;
        }
    }

    @Test public void parsesRequests() throws Exception {
        HttpServer.Request r = head("GET /api/thumb?pkg=com.a.b&x=%20y#frag HTTP/1.1\r\nHost: 1.2.3.4:8080\r\nX-Glass-Key: k\r\n\r\n");
        assertEquals("GET", r.method);
        assertEquals("/api/thumb", r.path);
        assertEquals("com.a.b", r.query.get("pkg"));
        assertEquals(" y", r.query.get("x"));
        assertEquals("k", r.header("x-glass-key"));
        assertEquals("1.2.3.4:8080", r.header("Host"));
        assertNull(head(""));
        r = head("\r\nPOST / HTTP/1.0\n\n");
        assertEquals("/", r.path);
        assertEquals("a+b", head("GET /?q=a+b HTTP/1.1\r\n\r\n").query.get("q")); // + is not a space here
    }

    @Test public void refusesBadRequests() {
        assertEquals(400, status("GET /../etc/passwd HTTP/1.1\r\n\r\n"));
        assertEquals(400, status("GET /%2e%2e/x HTTP/1.1\r\n\r\n"));
        assertEquals(400, status("GET /a%00b HTTP/1.1\r\n\r\n"));
        assertEquals(400, status("GET http://evil/ HTTP/1.1\r\n\r\n"));
        assertEquals(400, status("GET / HTTP/2\r\n\r\n"));
        assertEquals(400, status("get / HTTP/1.1\r\n\r\n"));
        assertEquals(400, status("GET /%zz HTTP/1.1\r\n\r\n"));
        assertEquals(400, status("GET / HTTP/1.1\r\nno colon\r\n\r\n"));
        assertEquals(400, status("GET / HTTP/1.1\r\nHost: x\r\n")); // cut off
        StringBuilder many = new StringBuilder("GET / HTTP/1.1\r\n");
        for (int i = 0; i < 70; i++) many.append("H").append(i).append(": v\r\n");
        assertEquals(431, status(many + "\r\n"));
        StringBuilder big = new StringBuilder("GET / HTTP/1.1\r\nX: ");
        for (int i = 0; i < 20_000; i++) big.append('a');
        assertEquals(431, status(big + "\r\n\r\n"));
    }

    @Test public void onlyHomeNetworkClients() throws Exception {
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("127.0.0.1")));
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("192.168.1.10")));
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("10.1.2.3")));
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("172.20.0.1")));
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("100.100.1.1"))); // CGNAT / Tailscale
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("fe80::1")));
        assertTrue(HttpServer.allowedClient(InetAddress.getByName("fd00::1")));
        assertFalse(HttpServer.allowedClient(InetAddress.getByName("8.8.8.8")));
        assertFalse(HttpServer.allowedClient(InetAddress.getByName("2001:4860::8888")));
    }

    // ---------------------------------------------------------------- a real server on the computer

    private static HttpServer echoServer() throws IOException {
        HttpServer s = new HttpServer(new HttpServer.Handler() {
            @Override public HttpServer.Response handle(HttpServer.Request r) throws IOException {
                String body = r.contentLength > 0 ? r.bodyText(1000) : "";
                return HttpServer.Response.text(200, r.method + " " + r.path + " " + body);
            }

            @Override public long maxBody(String method, String path) {
                return 1000;
            }
        });
        s.start(0);
        return s;
    }

    private static String raw(int port, String request) throws IOException {
        try (Socket sock = new Socket("127.0.0.1", port)) {
            sock.setSoTimeout(5000);
            OutputStream out = sock.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = sock.getInputStream();
            ByteArrayOutputStream got = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) got.write(buf, 0, n);
            return got.toString("UTF-8");
        }
    }

    @Test public void serverAnswersAndLimitsBodies() throws Exception {
        HttpServer s = echoServer();
        try {
            int port = s.port();
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/hello").openConnection();
            assertEquals(200, c.getResponseCode());
            assertEquals("nosniff", c.getHeaderField("X-Content-Type-Options"));
            assertTrue(new String(readAll(c.getInputStream()), StandardCharsets.UTF_8).startsWith("GET /hello"));

            String ok = raw(port, "POST /p HTTP/1.1\r\nContent-Length: 3\r\n\r\nabc");
            assertTrue(ok, ok.startsWith("HTTP/1.1 200") && ok.endsWith("POST /p abc"));
            String tooBig = raw(port, "POST /p HTTP/1.1\r\nContent-Length: 5000\r\n\r\nabc");
            assertTrue(tooBig, tooBig.startsWith("HTTP/1.1 413"));
            String chunked = raw(port, "POST /p HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n3\r\nabc\r\n0\r\n\r\n");
            assertTrue(chunked, chunked.startsWith("HTTP/1.1 411"));
            String bad = raw(port, "GET /../x HTTP/1.1\r\n\r\n");
            assertTrue(bad, bad.startsWith("HTTP/1.1 400"));
            String negative = raw(port, "POST /p HTTP/1.1\r\nContent-Length: -1\r\n\r\n");
            assertTrue(negative, negative.startsWith("HTTP/1.1 400"));
        } finally {
            s.stop();
        }
        assertFalse(s.isRunning());
    }

    /** A page opening fires many requests at once (thumbnails): they wait their turn, none is refused. */
    @Test public void burstOfRequestsAllAnswered() throws Exception {
        HttpServer s = echoServer();
        try {
            int port = s.port();
            int n = 24;
            java.util.concurrent.ExecutorService clients = java.util.concurrent.Executors.newFixedThreadPool(n);
            java.util.List<java.util.concurrent.Future<String>> answers = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                int id = i;
                answers.add(clients.submit(() -> raw(port, "GET /thumb" + id + " HTTP/1.1\r\n\r\n")));
            }
            for (java.util.concurrent.Future<String> a : answers) {
                String got = a.get(20, java.util.concurrent.TimeUnit.SECONDS);
                assertTrue(got, got.startsWith("HTTP/1.1 200"));
            }
            clients.shutdownNow();
        } finally {
            s.stop();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- key gate

    @Test public void gateOnePhoneAndLockout() {
        Gate g = new Gate();
        String key = g.key();
        assertEquals(22, key.length()); // 128 bits, base64url
        assertTrue(key.matches("[A-Za-z0-9_-]+"));
        long now = 1_000_000;
        assertEquals(Gate.Result.OK, g.check(key, "phone-one", now));
        assertTrue(g.phoneConnected(now));
        assertEquals(Gate.Result.BUSY, g.check(key, "phone-two", now + 1000));
        assertEquals(Gate.Result.OK, g.check(key, "phone-one", now + 2000));
        // the first phone goes quiet: the place frees up
        assertEquals(Gate.Result.OK, g.check(key, "phone-two", now + 2000 + Gate.LOCK_MS + 1));
        g.release();
        assertFalse(g.phoneConnected(now + 3000 + Gate.LOCK_MS));
        assertEquals(Gate.Result.BAD_KEY, g.check(key, "short", now)); // session id too short
        for (int i = 0; i < Gate.MAX_BAD_KEYS - 1; i++) assertEquals(Gate.Result.BAD_KEY, g.check("wrong", "phone-one", now));
        assertEquals(Gate.Result.LOCKED_OUT, g.check("wrong", "phone-one", now));
        assertEquals(Gate.Result.LOCKED_OUT, g.check(key, "phone-one", now)); // even the right key now
        String fresh = g.newKey();
        assertNotEquals(key, fresh);
        assertEquals(Gate.Result.OK, g.check(fresh, "phone-one", now));
        assertEquals(Gate.Result.BAD_KEY, g.check(null, "phone-one", now));
        assertFalse(Gate.constantTimeEquals("abc", "abd"));
        assertFalse(Gate.constantTimeEquals("abc", "abcd"));
        assertTrue(Gate.constantTimeEquals("abc", "abc"));
    }

    // ---------------------------------------------------------------- limits

    @Test public void limitsByDevice() {
        Limits hd = Limits.forDevice(false);
        assertEquals(60, hd.videoSeconds);
        assertTrue(hd.videoSizeOk(1920, 1080));
        assertTrue(hd.videoSizeOk(1080, 1920)); // portrait fits the same box
        assertFalse(hd.videoSizeOk(3840, 2160));
        assertFalse(hd.videoSizeOk(0, 1080));
        assertTrue(hd.hevc); // each video is test-decoded on the TV anyway
        Limits uhd = Limits.forDevice(true);
        assertTrue(uhd.videoSizeOk(3840, 2160));
        assertEquals(150 * Limits.MB, uhd.videoMax);
        assertTrue(Limits.roomFor(10 * Limits.MB, 300 * Limits.MB));
        assertFalse(Limits.roomFor(150 * Limits.MB, 300 * Limits.MB));
        assertFalse(Limits.roomFor(-1, 300 * Limits.MB));
    }

    // ---------------------------------------------------------------- backup

    private static byte[] zip(String[][] entries) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (String[] e : entries) {
                z.putNextEntry(new ZipEntry(e[0]));
                z.write(e[1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return b.toByteArray();
    }

    private static final String[] MANIFEST = {Backup.MANIFEST, "format=1\n"};

    private String stageFails(String[][] entries) throws IOException {
        File staging = tmp.newFolder();
        try {
            Backup.stage(new ByteArrayInputStream(zip(entries)), staging);
            return null;
        } catch (IOException e) {
            assertFalse("staging removed on failure", staging.exists() && staging.list().length > 0);
            return e.getMessage();
        }
    }

    @Test public void backupRoundTrip() throws Exception {
        File files = tmp.newFolder("files");
        Files.write(new File(files, "names.txt").toPath(), "com.a=Movies\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(files, "wallpaper.jpg").toPath(), new byte[] {1, 2, 3});
        new File(files, "icons").mkdirs();
        Files.write(new File(files, "icons/com.a.png").toPath(), new byte[] {9});
        Files.write(new File(files, "icons/evil name.png").toPath(), new byte[] {9}); // not a package name: left out
        Files.write(new File(files, "secret.txt").toPath(), new byte[] {7}); // not ours to export
        Properties prefs = new Properties();
        prefs.setProperty("language", "zh-TW");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Backup.export(files, prefs, "2.2.0", out);

        File other = tmp.newFolder("other");
        Files.write(new File(other, "dock.txt").toPath(), "old".getBytes(StandardCharsets.UTF_8)); // replaced by the import
        Backup.Staged staged = Backup.stage(new ByteArrayInputStream(out.toByteArray()), new File(tmp.getRoot(), "staging"));
        assertEquals("zh-TW", staged.prefs.getProperty("language"));
        Backup.apply(staged, other);
        assertEquals("com.a=Movies\n", new String(Files.readAllBytes(new File(other, "names.txt").toPath()), StandardCharsets.UTF_8));
        assertTrue(new File(other, "wallpaper.jpg").isFile());
        assertTrue(new File(other, "icons/com.a.png").isFile());
        assertFalse(new File(other, "icons/evil name.png").exists());
        assertFalse(new File(other, "secret.txt").exists());
        assertFalse(new File(other, "dock.txt").exists());
    }

    @Test public void backupRefusesBadFiles() throws Exception {
        assertNotNull(stageFails(new String[][] {MANIFEST, {"../escape.txt", "x"}}));
        assertNotNull(stageFails(new String[][] {MANIFEST, {"icons/../../x.png", "x"}}));
        assertNotNull(stageFails(new String[][] {MANIFEST, {"/abs.txt", "x"}}));
        assertNotNull(stageFails(new String[][] {MANIFEST, {"other.txt", "x"}}));
        assertNotNull(stageFails(new String[][] {MANIFEST, {"icons/sub/x.png", "x"}}));
        assertNotNull(stageFails(new String[][] {{"names.txt", "x"}})); // no manifest
        assertNotNull(stageFails(new String[][] {{Backup.MANIFEST, "format=99\n"}}));
        assertNotNull(stageFails(new String[][] {MANIFEST, {"names.txt", "a"}, {"names.txt", "b"}}));
        char[] big = new char[(int) Limits.MB + 10];
        java.util.Arrays.fill(big, 'a');
        assertNotNull(stageFails(new String[][] {MANIFEST, {"names.txt", new String(big)}}));
        assertNull(stageFails(new String[][] {MANIFEST, {"names.txt", "a"}, {"icons/com.x.png", "p"}}));
        assertEquals(-1, Backup.maxSize("icons/..png"));
        // not a zip at all
        File staging = tmp.newFolder();
        try {
            Backup.stage(new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)), staging);
            fail();
        } catch (IOException expected) {
        }
    }
}
