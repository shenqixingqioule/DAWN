package ai.ml;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本地推理服务接口：仅监听 127.0.0.1，使用原生 Socket 实现，不依赖任何 Java 模块或容器。
 * 提供 GET /health、GET /intents、POST /predict 三个端点。
 */
public final class LocalHttpApi {

    private ServerSocket server;
    private Thread acceptor;
    private volatile boolean running;
    private volatile int port = -1;

    public synchronized boolean start(int preferredPort) {
        if (running) return true;
        for (int p = preferredPort; p < preferredPort + 8; p++) {
            ServerSocket candidate = null;
            try {
                candidate = new ServerSocket();
                candidate.setReuseAddress(true);
                candidate.bind(new InetSocketAddress("127.0.0.1", p));
                server = candidate;
                port = p;
                running = true;
                InferenceService.setPort(p);
                acceptor = new Thread(this::acceptLoop, "dawn-ai-api");
                acceptor.setDaemon(true);
                acceptor.start();
                return true;
            } catch (IOException e) {
                closeQuietly(candidate);
            }
        }
        return false;
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = server.accept();
                socket.setSoTimeout(5000);
                Thread worker = new Thread(() -> handle(socket), "dawn-ai-api-req");
                worker.setDaemon(true);
                worker.start();
            } catch (IOException e) {
                if (!running) return;
                try { Thread.sleep(150); } catch (InterruptedException ignored) { return; }
            }
        }
    }

    private void handle(Socket socket) {
        try (Socket s = socket) {
            InputStream in = new BufferedInputStream(s.getInputStream());
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            int state = 0;
            int b;
            while ((b = in.read()) >= 0) {
                head.write(b);
                if (state == 0 && b == '\r') state = 1;
                else if (state == 1 && b == '\n') state = 2;
                else if (state == 2 && b == '\r') state = 3;
                else if (state == 3 && b == '\n') break;
                else state = 0;
                if (head.size() > 16384) break;
            }
            if (head.size() == 0) return;

            String[] reqLine = head.toString("UTF-8").split("\r\n");
            String[] request = reqLine[0].split(" ");
            String method = request.length > 0 ? request[0] : "GET";
            String target = request.length > 1 ? request[1] : "/";
            String queryString = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                queryString = target.substring(q + 1);
                target = target.substring(0, q);
            }

            int length = 0;
            for (String line : reqLine) {
                int idx = line.indexOf(':');
                if (idx > 0 && line.substring(0, idx).trim().equalsIgnoreCase("Content-Length")) {
                    try { length = Integer.parseInt(line.substring(idx + 1).trim()); }
                    catch (NumberFormatException ignored) { }
                }
            }
            byte[] body = new byte[Math.max(0, Math.min(length, 65536))];
            int read = 0;
            while (read < body.length) {
                int r = in.read(body, read, body.length - read);
                if (r < 0) break;
                read += r;
            }
            String payload = read == 0 ? "" : new String(body, 0, read, StandardCharsets.UTF_8);

            String json = route(method, target, queryString, payload);
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            OutputStream out = s.getOutputStream();
            String header = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: application/json; charset=utf-8\r\n"
                    + "Content-Length: " + bytes.length + "\r\n"
                    + "Connection: close\r\n"
                    + "Access-Control-Allow-Origin: *\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            out.write(bytes);
            out.flush();
        } catch (IOException ignored) {
            // 单次请求失败不影响服务
        }
    }

    static String route(String method, String path, String queryString, String body) {
        if ("/health".equals(path)) {
            return Json.write(InferenceService.health());
        }
        if ("/vector/stats".equals(path)) {
            return Json.write(RetrievalIndex.stats());
        }
        if ("/vector/search".equals(path)) {
            Map<String, String> params = parseQuery(queryString);
            String text = params.getOrDefault("q", "");
            int limit = 5;
            try { limit = Integer.parseInt(params.getOrDefault("k", "5")); }
            catch (NumberFormatException ignored) { }
            limit = Math.max(1, Math.min(50, limit));
            if (text.isBlank()) return error("缺少 q 参数");
            List<RetrievalIndex.Hit> hits = RetrievalIndex.search(text, limit);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("q", text);
            out.put("count", hits.size());
            List<Map<String, Object>> items = new ArrayList<>();
            for (RetrievalIndex.Hit hit : hits) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("text", hit.text);
                item.put("label", hit.label);
                item.put("score", hit.score);
                items.add(item);
            }
            out.put("hits", items);
            out.put("stats", RetrievalIndex.stats());
            return Json.write(out);
        }
        if ("/intents".equals(path)) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            IntentModel m = InferenceService.model();
            out.put("labels", m == null ? new ArrayList<String>() : m.labelList());
            return Json.write(out);
        }
        if ("/predict".equals(path)) {
            if (!"POST".equalsIgnoreCase(method)) {
                return error("请使用 POST 提交 {\"text\":\"...\"}");
            }
            String text = "";
            try {
                Object parsed = Json.parse(body == null || body.isBlank() ? "{}" : body);
                if (parsed instanceof Map<?, ?> m) {
                    Object t = m.get("text");
                    if (t == null) t = m.get("q");
                    if (t != null) text = String.valueOf(t);
                }
            } catch (RuntimeException e) {
                return error("请求体不是合法 JSON");
            }
            if (text.isBlank()) {
                return error("缺少 text 字段");
            }
            IntentModel.Prediction p = InferenceService.predict(text);
            if (p == null) {
                return error("模型尚未就绪");
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("text", text);
            out.put("label", p.label);
            out.put("confidence", p.confidence);
            out.put("scores", topScores(p, 5));
            out.put("model", InferenceService.note());
            return Json.write(out);
        }
        return error("未知接口: " + path);
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> out = new LinkedHashMap<>();
        if (query == null || query.isEmpty()) return out;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String key = pair.substring(0, eq);
            String value = pair.substring(eq + 1);
            try {
                out.put(java.net.URLDecoder.decode(key, "UTF-8"),
                        java.net.URLDecoder.decode(value, "UTF-8"));
            } catch (Exception ignored) { }
        }
        return out;
    }

    private static Map<String, Object> topScores(IntentModel.Prediction p, int limit) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < p.scores.length; i++) order.add(i);
        order.sort((a, b) -> Float.compare(p.scores[b], p.scores[a]));
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(limit, order.size()); i++) {
            int idx = order.get(i);
            out.put(p.labels[idx], p.scores[idx]);
        }
        return out;
    }

    private static String error(String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", false);
        out.put("error", message);
        return Json.write(out);
    }

    public synchronized void stop() {
        running = false;
        closeQuietly(server);
        server = null;
        if (acceptor != null) {
            acceptor.interrupt();
            acceptor = null;
        }
    }

    public boolean running() {
        return running;
    }

    public int port() {
        return port;
    }

    private static void closeQuietly(ServerSocket s) {
        if (s == null) return;
        try { s.close(); } catch (IOException ignored) { }
    }
}
