package cookwise.tests;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import cookwise.ai.AiClient;
import cookwise.ai.AiException;
import cookwise.ai.AiService;
import cookwise.repository.FileRecipeRepository;
import cookwise.server.CookWiseServer;
import cookwise.server.RunningServer;
import cookwise.service.RecipeManager;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/** Shared helpers for the plain-Java CookWise smoke tests. No test framework required. */
final class TestSupport {
    private TestSupport() {
    }

    // ------------------------------------------------------------------
    // Tiny test runner
    // ------------------------------------------------------------------

    @FunctionalInterface
    interface TestBody {
        void run() throws Exception;
    }

    static final class TestContext {
        private int total;
        private int failed;

        void test(String name, TestBody body) {
            total++;
            try {
                body.run();
                System.out.println("PASS  " + name);
            } catch (Throwable failure) {
                failed++;
                System.out.println("FAIL  " + name);
                failure.printStackTrace(System.out);
            }
        }

        int finish() {
            System.out.println();
            System.out.println(total + " test groups, " + (total - failed) + " passed, " + failed + " failed.");
            return failed;
        }
    }

    // ------------------------------------------------------------------
    // Assertions
    // ------------------------------------------------------------------

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static void eq(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static void notNull(Object value, String what) {
        if (value == null) {
            throw new AssertionError(what + ": expected a value but was null");
        }
    }

    // ------------------------------------------------------------------
    // JSON helpers
    // ------------------------------------------------------------------

    static String str(JsonObject object, String name) {
        return object.get(name).getAsString();
    }

    static int num(JsonObject object, String name) {
        return object.get(name).getAsInt();
    }

    static boolean bool(JsonObject object, String name) {
        return object.get(name).getAsBoolean();
    }

    static JsonObject obj(JsonObject object, String name) {
        return object.getAsJsonObject(name);
    }

    static JsonArray arr(JsonObject object, String name) {
        return object.getAsJsonArray(name);
    }

    static List<String> strings(JsonArray array) {
        List<String> values = new ArrayList<>();
        for (JsonElement element : array) {
            values.add(element.getAsString());
        }
        return values;
    }

    static List<String> list(JsonObject object, String name) {
        return strings(arr(object, name));
    }

    static List<String> recipeIds(JsonArray recipes) {
        List<String> ids = new ArrayList<>();
        for (JsonElement element : recipes) {
            ids.add(str(element.getAsJsonObject(), "id"));
        }
        return ids;
    }

    static JsonObject recipePayload(String title, String[] ingredients, int preparationTime, int servings,
            String[] steps) {
        JsonObject body = new JsonObject();
        body.addProperty("title", title);
        JsonArray ingredientArray = new JsonArray();
        for (String ingredient : ingredients) {
            ingredientArray.add(ingredient);
        }
        body.add("ingredients", ingredientArray);
        body.addProperty("preparationTime", preparationTime);
        body.addProperty("servings", servings);
        JsonArray stepArray = new JsonArray();
        for (String step : steps) {
            stepArray.add(step);
        }
        body.add("steps", stepArray);
        return body;
    }

    static String validNewRecipeJson() {
        return recipePayload("Lemon Pasta", new String[] {"pasta", "lemon"}, 12, 2,
                new String[] {"Boil pasta.", "Toss with lemon."}).toString();
    }

    static String interactionsReply(String modelText) {
        JsonObject root = new JsonObject();
        root.addProperty("id", "int_test");
        root.addProperty("status", "completed");
        JsonArray steps = new JsonArray();
        steps.add(modelOutputStep(new String[] {modelText}));
        root.add("steps", steps);
        return root.toString();
    }

    static JsonObject modelOutputStep(String[] textParts) {
        JsonObject step = new JsonObject();
        step.addProperty("type", "model_output");
        JsonArray content = new JsonArray();
        for (String text : textParts) {
            JsonObject part = new JsonObject();
            part.addProperty("type", "text");
            part.addProperty("text", text);
            content.add(part);
        }
        step.add("content", content);
        return step;
    }

    static String geminiErrorBody(String message) {
        JsonObject error = new JsonObject();
        error.addProperty("code", 400);
        error.addProperty("message", message);
        error.addProperty("status", "INVALID_ARGUMENT");
        JsonObject root = new JsonObject();
        root.add("error", error);
        return root.toString();
    }

    // ------------------------------------------------------------------
    // HTTP response wrapper
    // ------------------------------------------------------------------

    record Resp(int status, String body, HttpHeaders headers) {
        JsonElement json() {
            return JsonParser.parseString(body);
        }

        JsonObject object() {
            return json().getAsJsonObject();
        }

        JsonArray array() {
            return json().getAsJsonArray();
        }

        JsonObject error() {
            return object().getAsJsonObject("error");
        }

        String errorCode() {
            return error().get("code").getAsString();
        }

        String errorMessage() {
            return error().get("message").getAsString();
        }

        String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }

    // ------------------------------------------------------------------
    // Live server fixture: temp CSV + real engine + real HTTP server
    // ------------------------------------------------------------------

    static final class Fixture implements AutoCloseable {
        final Path dir;
        final Path csv;
        final RecipeManager manager;
        final AiService aiService;
        final RunningServer server;
        final String base;
        final HttpClient client;

        Fixture(AiService aiService) throws Exception {
            this.dir = Files.createTempDirectory("cookwise-smoke-");
            this.csv = dir.resolve("recipes.csv");
            this.manager = new RecipeManager(new FileRecipeRepository(csv));
            this.aiService = Objects.requireNonNull(aiService, "aiService");
            this.server = new CookWiseServer(manager, aiService, Path.of("web")).start(0);
            this.base = "http://127.0.0.1:" + server.port();
            this.client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .version(HttpClient.Version.HTTP_1_1)
                    .build();
        }

        static Fixture offline() throws Exception {
            return new Fixture(AiService.unconfigured(AiService.DEFAULT_MODEL));
        }

        static Fixture online() throws Exception {
            return online(new FakeAiClient());
        }

        static Fixture online(FakeAiClient fake) throws Exception {
            return new Fixture(AiService.configured(fake, AiService.DEFAULT_MODEL));
        }

        Resp request(String method, String path, String body) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(Duration.ofSeconds(30));
            if (body == null) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            }
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Resp(response.statusCode(), response.body(), response.headers());
        }

        Resp get(String path) throws Exception {
            return request("GET", path, null);
        }

        Resp head(String path) throws Exception {
            return request("HEAD", path, null);
        }

        Resp post(String path, String body) throws Exception {
            return request("POST", path, body);
        }

        Resp put(String path, String body) throws Exception {
            return request("PUT", path, body);
        }

        Resp delete(String path) throws Exception {
            return request("DELETE", path, null);
        }

        byte[] csvBytes() throws IOException {
            return Files.readAllBytes(csv);
        }

        /** Loads the CSV through a brand-new engine instance to prove persistence. */
        RecipeManager freshManager() {
            return new RecipeManager(new FileRecipeRepository(csv));
        }

        @Override
        public void close() throws Exception {
            try {
                server.close();
            } finally {
                deleteRecursively(dir);
            }
        }

        private static void deleteRecursively(Path root) {
            if (root == null || !Files.exists(root)) {
                return;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Temp cleanup is best-effort.
                    }
                });
            } catch (IOException ignored) {
                // Temp cleanup is best-effort.
            }
        }
    }

    // ------------------------------------------------------------------
    // Scripted fake AI client (counts calls, replays replies or exceptions)
    // ------------------------------------------------------------------

    static final class FakeAiClient implements AiClient {
        private final ArrayDeque<Object> script = new ArrayDeque<>();
        final AtomicInteger calls = new AtomicInteger();
        volatile String lastPrompt;
        volatile JsonObject lastSchema;

        FakeAiClient reply(String json) {
            synchronized (script) {
                script.add(json);
            }
            return this;
        }

        FakeAiClient fail(AiException exception) {
            synchronized (script) {
                script.add(exception);
            }
            return this;
        }

        @Override
        public String generateJson(String prompt, JsonObject responseSchema) throws AiException {
            calls.incrementAndGet();
            lastPrompt = prompt;
            lastSchema = responseSchema;
            Object next;
            synchronized (script) {
                next = script.poll();
            }
            if (next == null) {
                throw new AssertionError("FakeAiClient has no scripted reply left");
            }
            if (next instanceof AiException exception) {
                throw exception;
            }
            return (String) next;
        }
    }

    // ------------------------------------------------------------------
    // Local Gemini stub over real HTTP (for GeminiClient tests)
    // ------------------------------------------------------------------

    static final class StubGemini implements AutoCloseable {
        record Captured(String method, String path, String apiKey, String contentType, String body) {
        }

        private record Reply(int status, String body, long delayMs) {
        }

        final HttpServer server;
        final ExecutorService executor;
        private final ArrayDeque<Reply> script = new ArrayDeque<>();
        final AtomicInteger calls = new AtomicInteger();
        volatile Captured captured;

        StubGemini() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            executor = Executors.newVirtualThreadPerTaskExecutor();
            server.setExecutor(executor);
            server.createContext("/", exchange -> {
                calls.incrementAndGet();
                String body;
                try (var in = exchange.getRequestBody()) {
                    body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                captured = new Captured(
                        exchange.getRequestMethod(),
                        exchange.getRequestURI().getRawPath(),
                        exchange.getRequestHeaders().getFirst("x-goog-api-key"),
                        exchange.getRequestHeaders().getFirst("Content-Type"),
                        body);
                Reply reply;
                synchronized (script) {
                    reply = script.poll();
                }
                if (reply == null) {
                    reply = new Reply(500, "{\"error\":{\"message\":\"no scripted reply\"}}", 0);
                }
                if (reply.delayMs() > 0) {
                    try {
                        Thread.sleep(reply.delayMs());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
                try {
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(reply.status(), bytes.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                } catch (IOException ignored) {
                    // The client may have timed out and closed the connection first.
                } finally {
                    exchange.close();
                }
            });
            server.start();
        }

        StubGemini reply(int status, String body) {
            synchronized (script) {
                script.add(new Reply(status, body, 0));
            }
            return this;
        }

        StubGemini delayedReply(long delayMs, int status, String body) {
            synchronized (script) {
                script.add(new Reply(status, body, delayMs));
            }
            return this;
        }

        URI endpoint() {
            return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/interactions");
        }

        @Override
        public void close() {
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
