package cookwise.server;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cookwise.ai.AiException;
import cookwise.ai.AiNotConfiguredException;
import cookwise.ai.AiRateLimitException;
import cookwise.ai.AiRequestException;
import cookwise.ai.AiResponseFormatException;
import cookwise.ai.AiService;
import cookwise.ai.AiTimeoutException;
import cookwise.ai.ImportedRecipe;
import cookwise.ai.SwapPlan;
import cookwise.model.MatchResult;
import cookwise.model.Recipe;
import cookwise.server.JsonSupport.MatchResponse;
import cookwise.server.JsonSupport.MatchResultView;
import cookwise.server.JsonSupport.RecipeView;
import cookwise.server.RecipeValidator.ValidatedRecipe;
import cookwise.service.IngredientMatcher;
import cookwise.service.IngredientNormalizer;
import cookwise.service.RecipeManager;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local HTTP front end for the existing CookWise engine. Serves the static
 * browser app and a JSON API under {@code /api}. Binds loopback only.
 *
 * <p>All failures leave through {@link #handle(HttpExchange)} as a single JSON
 * error envelope; stack traces stay on the server console.
 */
public final class CookWiseServer {
    public static final int MAX_BODY_BYTES = 1024 * 1024;
    public static final String LOOPBACK_HOST = "127.0.0.1";

    private final RecipeManager manager;
    private final AiService aiService;
    private final Path webRoot;
    private final IngredientMatcher matcher = new IngredientMatcher();
    private final IngredientNormalizer normalizer = new IngredientNormalizer();
    private final Object engineLock = new Object();
    private final Gson gson = JsonSupport.GSON;

    public CookWiseServer(RecipeManager manager, AiService aiService, Path webRoot) {
        this.manager = Objects.requireNonNull(manager, "manager");
        this.aiService = Objects.requireNonNull(aiService, "aiService");
        this.webRoot = Objects.requireNonNull(webRoot, "webRoot").toAbsolutePath().normalize();
    }

    /** Starts the server on a loopback port; pass 0 for an ephemeral port. */
    public RunningServer start(int port) throws IOException {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress(LOOPBACK_HOST, port), 0);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        httpServer.setExecutor(executor);
        httpServer.createContext("/", this::handle);
        httpServer.start();
        return new RunningServer(httpServer, executor, httpServer.getAddress().getPort());
    }

    // ------------------------------------------------------------------
    // Boundary: every request passes through here and leaves with a response
    // ------------------------------------------------------------------

    private void handle(HttpExchange exchange) {
        try {
            String method = exchange.getRequestMethod() == null ? ""
                    : exchange.getRequestMethod().toUpperCase(Locale.ROOT);
            URI uri = exchange.getRequestURI();
            String rawPath = uri.getRawPath();
            if (rawPath == null || rawPath.isEmpty()) {
                rawPath = "/";
            }
            if (rawPath.equals("/api") || rawPath.startsWith("/api/")) {
                routeApi(exchange, method, rawPath, uri.getRawQuery());
            } else {
                serveStatic(exchange, method, rawPath);
            }
        } catch (ApiException e) {
            sendError(exchange, e.status(), e.code(), e.getMessage(), e.fields(), e.headers());
        } catch (AiException e) {
            ApiError error = mapAiException(e);
            sendError(exchange, error.status(), error.code(), e.getMessage(), Map.of(), Map.of());
        } catch (IllegalStateException | UncheckedIOException e) {
            System.err.println("[server] Storage failure: " + e.getMessage());
            e.printStackTrace(System.err);
            sendError(exchange, 500, "STORAGE_ERROR",
                    "The recipe file could not be read or written. Check the server console for details.",
                    Map.of(), Map.of());
        } catch (RuntimeException e) {
            System.err.println("[server] Unexpected failure handling " + exchange.getRequestMethod() + " "
                    + exchange.getRequestURI().getRawPath());
            e.printStackTrace(System.err);
            sendError(exchange, 500, "INTERNAL_ERROR",
                    "Something went wrong on the server. Check the server console for details.",
                    Map.of(), Map.of());
        } catch (IOException e) {
            System.err.println("[server] Request I/O failed: " + e.getMessage());
        } finally {
            exchange.close();
        }
    }

    private record ApiError(int status, String code) {
    }

    private static ApiError mapAiException(AiException exception) {
        if (exception instanceof AiNotConfiguredException) {
            return new ApiError(503, "AI_NOT_CONFIGURED");
        }
        if (exception instanceof AiResponseFormatException) {
            return new ApiError(422, "AI_UNUSABLE_RESPONSE");
        }
        if (exception instanceof AiRateLimitException) {
            return new ApiError(429, "AI_RATE_LIMITED");
        }
        if (exception instanceof AiTimeoutException) {
            return new ApiError(504, "AI_TIMEOUT");
        }
        if (exception instanceof AiRequestException) {
            return new ApiError(502, "AI_UPSTREAM_ERROR");
        }
        return new ApiError(502, "AI_UPSTREAM_ERROR");
    }

    // ------------------------------------------------------------------
    // API routing
    // ------------------------------------------------------------------

    private void routeApi(HttpExchange exchange, String method, String rawPath, String rawQuery)
            throws ApiException, AiException, IOException {
        if (rawPath.equals("/api/ai/status")) {
            requireMethod(method, "GET");
            sendJson(exchange, 200, aiService.status());
            return;
        }
        if (rawPath.equals("/api/ai/swaps")) {
            requireMethod(method, "POST");
            handleSwaps(exchange);
            return;
        }
        if (rawPath.equals("/api/ai/import")) {
            requireMethod(method, "POST");
            handleImport(exchange);
            return;
        }
        if (rawPath.equals("/api/recipes")) {
            if (method.equals("GET")) {
                handleListRecipes(exchange, rawQuery);
                return;
            }
            if (method.equals("POST")) {
                handleCreateRecipe(exchange);
                return;
            }
            throw new MethodNotAllowedException("GET, POST");
        }
        if (rawPath.startsWith("/api/recipes/")) {
            String rawId = rawPath.substring("/api/recipes/".length());
            if (rawId.isEmpty() || rawId.contains("/")) {
                throw new NotFoundException("Endpoint not found.");
            }
            String id = decodePathSegment(rawId);
            if (id.isBlank()) {
                throw new NotFoundException("Recipe not found.");
            }
            switch (method) {
                case "GET" -> handleGetRecipe(exchange, id);
                case "PUT" -> handleUpdateRecipe(exchange, id);
                case "DELETE" -> handleDeleteRecipe(exchange, id);
                default -> throw new MethodNotAllowedException("GET, PUT, DELETE");
            }
            return;
        }
        if (rawPath.equals("/api/match")) {
            requireMethod(method, "POST");
            handleMatch(exchange);
            return;
        }
        throw new NotFoundException("Endpoint not found.");
    }

    private static void requireMethod(String method, String... allowed) throws MethodNotAllowedException {
        for (String candidate : allowed) {
            if (candidate.equals(method)) {
                return;
            }
        }
        throw new MethodNotAllowedException(String.join(", ", allowed));
    }

    private static String decodePathSegment(String raw) throws ApiException {
        try {
            return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw BadRequestException.badRequest("The request path is not valid.");
        }
    }

    private static String parseQueryParam(String rawQuery, String name) throws ApiException {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }
        for (String pair : rawQuery.split("&", -1)) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String rawKey = equals >= 0 ? pair.substring(0, equals) : pair;
            String rawValue = equals >= 0 ? pair.substring(equals + 1) : "";
            String key;
            String value;
            try {
                key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8);
                value = URLDecoder.decode(rawValue, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                throw BadRequestException.badRequest("The query string is not valid.");
            }
            if (key.equals(name)) {
                return value;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Recipe CRUD and search
    // ------------------------------------------------------------------

    private void handleListRecipes(HttpExchange exchange, String rawQuery) throws ApiException, IOException {
        String titleFilter = parseQueryParam(rawQuery, "title");
        List<RecipeView> views = new ArrayList<>();
        synchronized (engineLock) {
            ArrayList<Recipe> recipes;
            if (titleFilter != null && !titleFilter.trim().isEmpty()) {
                recipes = manager.searchByTitle(titleFilter.trim());
            } else {
                recipes = manager.getAllRecipes();
            }
            for (Recipe recipe : recipes) {
                views.add(RecipeView.from(recipe));
            }
        }
        sendJson(exchange, 200, views);
    }

    private void handleGetRecipe(HttpExchange exchange, String id) throws ApiException, IOException {
        RecipeView view;
        synchronized (engineLock) {
            Recipe recipe = manager.findById(id);
            if (recipe == null) {
                throw new NotFoundException("Recipe not found.");
            }
            view = RecipeView.from(recipe);
        }
        sendJson(exchange, 200, view);
    }

    private void handleCreateRecipe(HttpExchange exchange) throws ApiException, IOException {
        JsonObject body = readJsonObject(exchange);
        ValidatedRecipe input = RecipeValidator.validate(body);
        RecipeView saved;
        synchronized (engineLock) {
            Recipe recipe = new Recipe(input.title(), input.ingredients(), input.preparationTime(),
                    input.servings(), input.steps());
            if (!manager.addRecipe(recipe)) {
                throw new IllegalStateException("The new recipe could not be saved.");
            }
            saved = RecipeView.from(recipe);
        }
        exchange.getResponseHeaders().set("Location", "/api/recipes/" + saved.id());
        sendJson(exchange, 201, saved);
    }

    private void handleUpdateRecipe(HttpExchange exchange, String id) throws ApiException, IOException {
        String existingId;
        synchronized (engineLock) {
            Recipe existing = manager.findById(id);
            if (existing == null) {
                throw new NotFoundException("Recipe not found.");
            }
            existingId = existing.getId();
        }
        JsonObject body = readJsonObject(exchange);
        ValidatedRecipe input = RecipeValidator.validate(body);
        RecipeView updated;
        synchronized (engineLock) {
            Recipe existing = manager.findById(existingId);
            if (existing == null) {
                throw new NotFoundException("Recipe not found.");
            }
            boolean ok = manager.updateRecipe(existingId, input.title(), input.ingredients(),
                    input.preparationTime(), input.servings(), input.steps());
            if (!ok) {
                throw new IllegalStateException("The recipe could not be updated.");
            }
            updated = RecipeView.from(existing);
        }
        sendJson(exchange, 200, updated);
    }

    private void handleDeleteRecipe(HttpExchange exchange, String id) throws ApiException, IOException {
        synchronized (engineLock) {
            Recipe existing = manager.findById(id);
            if (existing == null || !manager.deleteRecipe(existing.getId())) {
                throw new NotFoundException("Recipe not found.");
            }
        }
        sendNoContent(exchange);
    }

    // ------------------------------------------------------------------
    // Matching and optional AI features
    // ------------------------------------------------------------------

    private void handleMatch(HttpExchange exchange) throws ApiException, IOException {
        JsonObject body = readJsonObject(exchange);
        String rawIngredients = requiredNonBlankString(body, "ingredients", "Enter at least one ingredient.");
        List<MatchResultView> results = new ArrayList<>();
        synchronized (engineLock) {
            ArrayList<MatchResult> matches = manager.searchByIngredients(rawIngredients);
            for (MatchResult match : matches) {
                results.add(MatchResultView.from(match));
            }
        }
        sendJson(exchange, 200, new MatchResponse(List.copyOf(results)));
    }

    private void handleSwaps(HttpExchange exchange) throws ApiException, AiException, IOException {
        // Configuration is checked before the body is read so a missing key is
        // reported the same way regardless of payload.
        aiService.requireConfigured();

        JsonObject body = readJsonObject(exchange);
        Map<String, String> errors = new LinkedHashMap<>();
        String recipeId = readStringField(body, "recipeId", "Recipe ID is required.", errors);
        String rawIngredients = readStringField(body, "ingredients", "Enter at least one ingredient.", errors);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }

        String canonicalId;
        String recipeTitle;
        List<String> recipeIngredients;
        List<String> missing;
        ArrayList<String> pantryTokens;
        synchronized (engineLock) {
            Recipe recipe = manager.findById(recipeId);
            if (recipe == null) {
                throw new NotFoundException("Recipe not found.");
            }
            canonicalId = recipe.getId();
            recipeTitle = recipe.getTitle();
            recipeIngredients = List.copyOf(recipe.getIngredients());
            pantryTokens = normalizer.splitCommaInput(rawIngredients);
            // Missing items are recomputed from the stored recipe and the pantry;
            // the browser never gets to claim what is missing.
            MatchResult match = matcher.match(recipe, pantryTokens);
            missing = List.copyOf(match.getMissingIngredients());
        }
        if (missing.isEmpty()) {
            throw new NoMissingIngredientsException();
        }

        SwapPlan plan = aiService.suggestSwaps(canonicalId, recipeTitle, recipeIngredients, missing, pantryTokens);
        sendJson(exchange, 200, plan);
    }

    private void handleImport(HttpExchange exchange) throws ApiException, AiException, IOException {
        aiService.requireConfigured();

        JsonObject body = readJsonObject(exchange);
        String text = requiredNonBlankString(body, "text", "Paste some recipe text first.");
        if (text.length() > AiService.MAX_IMPORT_TEXT) {
            throw new ValidationException("text",
                    "Recipe text must be " + AiService.MAX_IMPORT_TEXT + " characters or fewer.");
        }
        ImportedRecipe extracted = aiService.extractRecipe(text);
        sendJson(exchange, 200, extracted);
    }

    // ------------------------------------------------------------------
    // Request parsing
    // ------------------------------------------------------------------

    private JsonObject readJsonObject(HttpExchange exchange) throws ApiException, IOException {
        return JsonSupport.parseObject(readBody(exchange));
    }

    private String readBody(HttpExchange exchange) throws ApiException, IOException {
        String contentLength = exchange.getRequestHeaders().getFirst("Content-Length");
        if (contentLength != null) {
            try {
                if (Long.parseLong(contentLength.trim()) > MAX_BODY_BYTES) {
                    throw new PayloadTooLargeException(tooLargeMessage());
                }
            } catch (NumberFormatException ignored) {
                // Fall through to the counted read below.
            }
        }
        try (InputStream in = exchange.getRequestBody();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BODY_BYTES) {
                    throw new PayloadTooLargeException(tooLargeMessage());
                }
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    private static String tooLargeMessage() {
        return "Request body is too large. The maximum is 1 MiB.";
    }

    private static String readStringField(JsonObject body, String field, String message,
            Map<String, String> errors) {
        JsonElement element = body.get(field);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            errors.put(field, message);
            return null;
        }
        String value = element.getAsString().trim();
        if (value.isEmpty()) {
            errors.put(field, message);
            return null;
        }
        return value;
    }

    private static String requiredNonBlankString(JsonObject body, String field, String message)
            throws ValidationException {
        Map<String, String> errors = new LinkedHashMap<>();
        String value = readStringField(body, field, message, errors);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return value;
    }

    // ------------------------------------------------------------------
    // Static assets
    // ------------------------------------------------------------------

    private void serveStatic(HttpExchange exchange, String method, String rawPath)
            throws ApiException, IOException {
        if (!method.equals("GET") && !method.equals("HEAD")) {
            throw new MethodNotAllowedException("GET, HEAD");
        }
        String decoded;
        try {
            decoded = URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("Page not found.");
        }
        if (decoded.indexOf('\0') >= 0 || decoded.indexOf('\\') >= 0) {
            throw new NotFoundException("Page not found.");
        }
        String relative = decoded.equals("/") ? "index.html" : decoded.substring(1);
        if (relative.isEmpty() || relative.endsWith("/")) {
            throw new NotFoundException("Page not found.");
        }
        Path file;
        try {
            file = webRoot.resolve(relative).normalize();
        } catch (InvalidPathException e) {
            throw new NotFoundException("Page not found.");
        }
        if (!file.startsWith(webRoot) || file.equals(webRoot) || !Files.isRegularFile(file)) {
            throw new NotFoundException("Page not found.");
        }
        byte[] content;
        try {
            content = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            throw new NotFoundException("Page not found.");
        }

        Headers responseHeaders = exchange.getResponseHeaders();
        responseHeaders.set("Content-Type", contentTypeFor(relative));
        responseHeaders.set("X-Content-Type-Options", "nosniff");
        responseHeaders.set("Cache-Control", "no-cache");
        if (method.equals("HEAD")) {
            responseHeaders.set("Content-Length", Integer.toString(content.length));
            exchange.sendResponseHeaders(200, -1);
            return;
        }
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(content);
        }
    }

    private static String contentTypeFor(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return "text/html; charset=utf-8";
        }
        if (lower.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) {
            return "text/javascript; charset=utf-8";
        }
        if (lower.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        if (lower.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".ico")) {
            return "image/x-icon";
        }
        if (lower.endsWith(".txt")) {
            return "text/plain; charset=utf-8";
        }
        return "application/octet-stream";
    }

    // ------------------------------------------------------------------
    // Responses
    // ------------------------------------------------------------------

    private void sendJson(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] data = gson.toJson(body).getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, data.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(data);
        }
    }

    private void sendNoContent(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(204, -1);
    }

    /** Writes an error envelope; never throws, so the exchange is always closed cleanly. */
    private void sendError(HttpExchange exchange, int status, String code, String message,
            Map<String, String> fields, Map<String, String> headers) {
        try {
            if (exchange.getResponseCode() != -1) {
                return; // A response was already started; too late to replace it.
            }
            byte[] data = gson.toJson(JsonSupport.errorEnvelope(code, message, fields))
                    .getBytes(StandardCharsets.UTF_8);
            Headers responseHeaders = exchange.getResponseHeaders();
            for (Map.Entry<String, String> header : headers.entrySet()) {
                responseHeaders.set(header.getKey(), header.getValue());
            }
            responseHeaders.set("Content-Type", "application/json; charset=utf-8");
            responseHeaders.set("X-Content-Type-Options", "nosniff");
            responseHeaders.set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(status, data.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(data);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[server] Could not write error response: " + e.getMessage());
        }
    }
}
