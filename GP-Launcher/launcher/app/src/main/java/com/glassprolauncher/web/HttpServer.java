package com.glassprolauncher.web;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A deliberately small HTTP/1.1 server for the phone page: one request per connection, bodies only
 * with Content-Length (no chunked uploads), strict limits on header size, body size and time, and
 * only clients on the local network. Plain Java with no Android in it, so it is tested on the
 * computer. Handlers never see a malformed request: those are answered here with 4xx.
 */
public final class HttpServer {

    /** Answers one request. Read the body (if wanted) from request.body; it is limited to its length. */
    public interface Handler {
        Response handle(Request request) throws Exception;

        /** The largest body allowed for this method and path; bigger requests get 413 unread. */
        long maxBody(String method, String path);
    }

    public static final int MAX_HEADER_BYTES = 16 * 1024;
    public static final int MAX_HEADERS = 60;
    /** How long a client may take between bytes before the connection is dropped (slow-sender guard). */
    public static final int READ_TIMEOUT_MS = 20_000;
    public static final int MAX_CONNECTIONS = 6;
    /** Connections that may wait for a worker before new ones are turned away. */
    public static final int MAX_QUEUED = 32;
    public static final int MAX_REQUESTS_PER_MINUTE = 900;

    private final Handler handler;
    private ServerSocket socket;
    private ExecutorService pool;
    private Thread acceptThread;
    private volatile boolean running;
    private long windowStart;
    private int windowCount;

    public HttpServer(Handler handler) {
        this.handler = handler;
    }

    /** Starts on the first free port from the list (0 = any). Returns the port. */
    public synchronized int start(int... ports) throws IOException {
        if (running) return socket.getLocalPort();
        IOException last = null;
        for (int port : ports) {
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                // A queue deep enough for a page's burst of thumbnails: Linux makes extra connections wait, but
                // Windows (where the tests run) refuses them once the queue is full
                s.bind(new InetSocketAddress(port), 50);
                socket = s;
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (socket == null) throw last != null ? last : new IOException("no port");
        // A page opening asks for many thumbnails at once: a short queue lets them wait their turn
        // instead of failing; past that the server answers "busy" rather than piling up sockets
        ThreadPoolExecutor p = new ThreadPoolExecutor(MAX_CONNECTIONS, MAX_CONNECTIONS, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(MAX_QUEUED));
        p.allowCoreThreadTimeOut(true); // no idle threads kept while nobody is using the page
        pool = p;
        running = true;
        acceptThread = new Thread(this::acceptLoop, "glass-web-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return socket.getLocalPort();
    }

    public int port() {
        ServerSocket s = socket;
        return s == null ? -1 : s.getLocalPort();
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized void stop() {
        running = false;
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
        socket = null;
        if (pool != null) pool.shutdownNow();
        pool = null;
    }

    private void acceptLoop() {
        ServerSocket s = socket;
        while (running && s != null) {
            Socket client;
            try {
                client = s.accept();
            } catch (IOException e) {
                if (!running) return;
                continue;
            }
            if (!allowedClient(client.getInetAddress()) || !takeRequestSlot()) {
                closeQuietly(client);
                continue;
            }
            try {
                pool.execute(() -> serve(client));
            } catch (RejectedExecutionException | NullPointerException e) {
                // every worker busy: answer quickly rather than queue
                try {
                    client.setSoTimeout(2000);
                    writeSimple(client.getOutputStream(), 503, "busy");
                } catch (IOException ignored) {
                }
                closeQuietly(client);
            }
        }
    }

    private synchronized boolean takeRequestSlot() {
        long now = System.currentTimeMillis();
        if (now - windowStart > 60_000) {
            windowStart = now;
            windowCount = 0;
        }
        return ++windowCount <= MAX_REQUESTS_PER_MINUTE;
    }

    /** Loopback, private (10/8, 172.16/12, 192.168/16), link-local, and IPv6 unique-local addresses only. */
    public static boolean allowedClient(InetAddress a) {
        if (a == null) return false;
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        if (a instanceof Inet6Address) {
            byte first = a.getAddress()[0];
            return (first & 0xFE) == 0xFC; // fc00::/7
        }
        if (a instanceof Inet4Address) {
            byte[] b = a.getAddress();
            return (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64; // 100.64/10 (carrier-grade NAT, some mesh Wi-Fi)
        }
        return false;
    }

    private void serve(Socket client) {
        try {
            client.setSoTimeout(READ_TIMEOUT_MS);
            client.setTcpNoDelay(true);
            InputStream in = client.getInputStream();
            OutputStream out = new BufferedOutputStream(client.getOutputStream(), 32 * 1024);
            Request request;
            try {
                request = readHead(in);
            } catch (BadRequest e) {
                writeSimple(out, e.status, e.getMessage());
                return;
            }
            if (request == null) return;
            request.remoteAddress = client.getInetAddress();
            String te = request.header("transfer-encoding");
            if (te != null && !te.equalsIgnoreCase("identity")) {
                writeSimple(out, 411, "length required");
                return;
            }
            long length = 0;
            String cl = request.header("content-length");
            if (cl != null) {
                try {
                    length = Long.parseLong(cl.trim());
                } catch (NumberFormatException e) {
                    writeSimple(out, 400, "bad length");
                    return;
                }
                if (length < 0) {
                    writeSimple(out, 400, "bad length");
                    return;
                }
            }
            if (length > handler.maxBody(request.method, request.path)) {
                writeSimple(out, 413, "too large");
                return;
            }
            LimitedInputStream body = new LimitedInputStream(in, length);
            request.body = body;
            request.contentLength = length;
            Response response;
            try {
                response = handler.handle(request);
            } catch (Exception e) {
                response = Response.text(500, "error");
            }
            if (response == null) response = Response.text(404, "not found");
            // anything the handler didn't read is drained so the client sees our answer, not a reset
            if (!body.drain(4L * 1024 * 1024)) response.headers.put("Connection", "close");
            response.write(out, "HEAD".equals(request.method));
            out.flush();
        } catch (SocketException ignored) {
        } catch (Throwable ignored) {
            // nothing a client sends may bring the server (or Glass) down
        } finally {
            closeQuietly(client);
        }
    }

    // ---------------------------------------------------------------- parsing

    static final class BadRequest extends Exception {
        final int status;

        BadRequest(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    /** Reads the request line and headers, or null if the client closed without sending anything. */
    static Request readHead(InputStream in) throws IOException, BadRequest {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int total = 0;
        String requestLine = null;
        Map<String, String> headers = new LinkedHashMap<>();
        while (true) {
            int c = in.read();
            if (c < 0) {
                if (requestLine == null && total == 0) return null;
                throw new BadRequest(400, "incomplete");
            }
            if (++total > MAX_HEADER_BYTES) throw new BadRequest(431, "headers too large");
            if (c == '\n') {
                String text = line.toString("ISO-8859-1");
                if (text.endsWith("\r")) text = text.substring(0, text.length() - 1);
                line.reset();
                if (requestLine == null) {
                    if (text.isEmpty()) continue; // tolerate a stray blank line before the request
                    requestLine = text;
                } else if (text.isEmpty()) {
                    break;
                } else {
                    int colon = text.indexOf(':');
                    if (colon <= 0) throw new BadRequest(400, "bad header");
                    if (headers.size() >= MAX_HEADERS) throw new BadRequest(431, "too many headers");
                    headers.put(text.substring(0, colon).trim().toLowerCase(Locale.ROOT), text.substring(colon + 1).trim());
                }
            } else {
                line.write(c);
            }
        }
        String[] parts = requestLine.split(" ");
        if (parts.length != 3 || !parts[2].startsWith("HTTP/1.")) throw new BadRequest(400, "bad request line");
        String method = parts[0];
        if (!method.matches("[A-Z]{1,10}")) throw new BadRequest(400, "bad method");
        String target = parts[1];
        if (!target.startsWith("/") || target.length() > 2048) throw new BadRequest(400, "bad target");
        Request r = new Request();
        r.method = method;
        r.headers = headers;
        int hash = target.indexOf('#');
        if (hash >= 0) target = target.substring(0, hash);
        int q = target.indexOf('?');
        r.path = decode(q >= 0 ? target.substring(0, q) : target);
        if (r.path == null || r.path.contains("..") || r.path.indexOf('\0') >= 0) throw new BadRequest(400, "bad path");
        r.query = new HashMap<>();
        if (q >= 0) {
            for (String pair : target.substring(q + 1).split("&")) {
                if (pair.isEmpty()) continue;
                int eq = pair.indexOf('=');
                String k = decode(eq >= 0 ? pair.substring(0, eq) : pair);
                String v = decode(eq >= 0 ? pair.substring(eq + 1) : "");
                if (k == null || v == null) throw new BadRequest(400, "bad query");
                r.query.put(k, v);
            }
        }
        return r;
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- request / response

    public static final class Request {
        public String method, path;
        public Map<String, String> headers;
        public Map<String, String> query;
        public InputStream body;
        public long contentLength;
        public InetAddress remoteAddress;

        public String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }

        /** The whole body as text (for small JSON bodies). */
        public String bodyText(int max) throws IOException {
            if (contentLength > max) throw new IOException("too big");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = body.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) throw new IOException("too big");
            }
            return out.toString("UTF-8");
        }
    }

    public static final class Response {
        public final int status;
        public final String contentType;
        public final byte[] bytes;
        public final File file;
        public final Map<String, String> headers = new LinkedHashMap<>();

        private Response(int status, String contentType, byte[] bytes, File file) {
            this.status = status;
            this.contentType = contentType;
            this.bytes = bytes;
            this.file = file;
        }

        public static Response bytes(int status, String contentType, byte[] bytes) {
            return new Response(status, contentType, bytes, null);
        }

        public static Response text(int status, String text) {
            return bytes(status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
        }

        public static Response json(int status, String json) {
            return bytes(status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        }

        public static Response file(String contentType, File file) {
            return new Response(200, contentType, null, file);
        }

        public Response header(String name, String value) {
            headers.put(name, value);
            return this;
        }

        void write(OutputStream out, boolean headOnly) throws IOException {
            long length = file != null ? file.length() : bytes.length;
            StringBuilder sb = new StringBuilder();
            sb.append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n");
            sb.append("Content-Type: ").append(contentType).append("\r\n");
            sb.append("Content-Length: ").append(length).append("\r\n");
            sb.append("Connection: close\r\n");
            sb.append("X-Content-Type-Options: nosniff\r\n");
            sb.append("Referrer-Policy: no-referrer\r\n");
            if (!headers.containsKey("Cache-Control")) sb.append("Cache-Control: no-store\r\n");
            for (Map.Entry<String, String> h : headers.entrySet()) {
                if (h.getKey().equalsIgnoreCase("Connection")) continue;
                sb.append(h.getKey()).append(": ").append(h.getValue()).append("\r\n");
            }
            sb.append("\r\n");
            out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (headOnly) return;
            if (file != null) {
                try (InputStream in = new FileInputStream(file)) {
                    byte[] buf = new byte[32 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            } else {
                out.write(bytes);
            }
        }
    }

    static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 204: return "No Content";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 411: return "Length Required";
            case 413: return "Payload Too Large";
            case 415: return "Unsupported Media Type";
            case 422: return "Unprocessable Entity";
            case 423: return "Locked";
            case 429: return "Too Many Requests";
            case 431: return "Request Header Fields Too Large";
            case 503: return "Service Unavailable";
            case 507: return "Insufficient Storage";
            default: return status >= 500 ? "Server Error" : "Error";
        }
    }

    static void writeSimple(OutputStream out, int status, String text) throws IOException {
        Response.text(status, text).write(out, false);
        out.flush();
    }

    /** An InputStream that ends after exactly `remaining` bytes of the underlying stream. */
    static final class LimitedInputStream extends InputStream {
        private final InputStream in;
        private long remaining;

        LimitedInputStream(InputStream in, long length) {
            this.in = in;
            this.remaining = length;
        }

        @Override public int read() throws IOException {
            if (remaining <= 0) return -1;
            int c = in.read();
            if (c < 0) throw new IOException("body cut short");
            remaining--;
            return c;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) return -1;
            int n = in.read(b, off, (int) Math.min(len, remaining));
            if (n < 0) throw new IOException("body cut short");
            remaining -= n;
            return n;
        }

        @Override public int available() throws IOException {
            return (int) Math.min(in.available(), remaining);
        }

        long remaining() {
            return remaining;
        }

        /** Skips what's left if it is no more than max; false if more was left (the connection must close). */
        boolean drain(long max) {
            if (remaining > max) return false;
            try {
                byte[] buf = new byte[8192];
                while (remaining > 0 && read(buf, 0, buf.length) > 0) { /* skip */ }
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }

    private static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }
}
