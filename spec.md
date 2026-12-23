# CookWise Web GUI + Optional AI Assistant — Spec

## Problem Statement

CookWise is a Java 21 Object-Oriented Programming course project whose documented interface is a console menu. It already stores recipes in a local CSV file, validates recipe fields in the domain model, normalizes ingredient names, and ranks recipes by ingredient coverage. An optional Swing window exists, but it is read-only and does not let a user add, edit, or delete recipes.

Students demonstrating or using CookWise therefore have to fall back to typing menu numbers in a terminal to manage recipes. There is also no help for the most common cooking dead end: a recipe matches most of what the user has, but one or two ingredients are missing, and the user does not know a sensible substitute. Finally, bringing a recipe found as plain text (from a message, a website, or notes) into the collection means manually retyping every ingredient, time, serving count, and step.

The project needs a browser-based graphical interface built with plain HTML, CSS, and JavaScript that is a real front end to the existing Java engine, keeps every existing feature working exactly as before, and adds two optional AI-assisted features — substitution suggestions on match results and free-text recipe import — without ever making the core application depend on AI, the internet, or an API key.

## Solution

A local web application served by a small Java HTTP server that sits in front of the existing `RecipeManager` service layer. The browser loads a single-page interface with two views — **My Recipes** and **Match** — from static HTML, CSS, and JavaScript assets served by the same Java process. The engine remains the single source of truth for validation, normalization, matching, ranking, and CSV persistence; the browser never reads or writes `recipes.csv` directly.

The AI features are strictly optional enhancements:

- **AI swaps (gap coach):** on a match result that has missing ingredients, the user can click "Suggest swaps". The server recomputes the missing ingredients with the existing matcher, asks Google Gemini for realistic substitutes for each missing ingredient, caches the answer in memory, and returns a structured result rendered inside the result card with an advisory label. Nothing from the AI is ever saved.
- **AI recipe import:** inside My Recipes, the user pastes free-form recipe text and clicks "Extract". The server asks Gemini to turn the text into recipe fields and returns them without saving. The Add Recipe form opens pre-filled for review, and the user must confirm with Save, which goes through the existing domain validation and ID generation.

The API key is read only by the Java server from an environment variable or a gitignored local `.env` file. It never reaches the browser and is never logged. When no key is present, or an AI call fails, the deterministic parts of the application continue to work and the AI controls explain what is unavailable.

All new code applies deliberate exception-handling design: a small checked exception hierarchy for AI failures, explicit validation and not-found errors at the HTTP boundary, a single error envelope with meaningful status codes, try-with-resources on all streams, and stack traces confined to server-side logs.

## User Stories

1. As a CookWise user, I want to run one Java command and open the app at a local URL, so that I can use CookWise without typing menu numbers in a terminal.
2. As a CookWise user, I want the browser interface served by the same Java process as the engine, so that I do not need to install Node.js, a bundler, or a separate web server.
3. As a CookWise user, I want to see an AI status indicator in the header showing whether AI is configured, so that I know before clicking what will work.
4. As a CookWise user with no API key, I want every non-AI feature to work normally, so that the app is fully usable offline.
5. As a CookWise user, I want my recipe list loaded from the existing CSV file on startup, so that the web GUI and the CLI see the same data.
6. As a CookWise user, I want to see each recipe's ID, title, preparation time, servings, ingredient count, and step count in a table, so that I can scan my collection quickly.
7. As a CookWise user, I want to select a recipe and see its full details — title, ingredients, preparation time, servings, and numbered steps — so that I can cook from it.
8. As a CookWise user, I want to search recipes by title through the existing title-search behavior, so that I can find a recipe by name.
9. As a CookWise user, I want to add a recipe through a form with title, ingredients, preparation time, servings, and steps, so that I can grow my collection from the browser.
10. As a CookWise user, I want clear field-level validation messages when I submit an incomplete or invalid recipe, so that I know exactly which field to fix.
11. As a CookWise user, I want the saved recipe to receive an ID from the existing model and be persisted to the same CSV file, so that ID generation and storage stay consistent with the CLI.
12. As a CookWise user, I want to edit an existing recipe in a pre-filled form, so that I can correct or improve it without deleting and re-adding it.
13. As a CookWise user, I want to delete a recipe only after confirming, so that I do not remove it by accident.
14. As a CookWise user, I want an explicit empty state when no recipes match a title search or when the collection has been emptied, so that I am never left guessing whether the app is broken.
15. As a CookWise user, I want to enter the ingredients I have on hand, separated by commas, and see recipes ranked by coverage percentage, so that I can decide what to cook right now.
16. As a CookWise user, I want each match result to show a coverage bar and the exact missing ingredients, so that I can see how close I am to cooking it.
17. As a CookWise user, I want ties between equal coverage percentages broken alphabetically by title, exactly as the existing matcher does, so that ranking matches the CLI and Swing GUI.
18. As a CookWise user, I want zero-match recipes excluded and a clear message when nothing matches, so that results are not cluttered with irrelevant recipes.
19. As a CookWise user, I want an empty pantry input rejected with a helpful message, so that I do not trigger a meaningless search.
20. As a CookWise user, I want to click "Suggest swaps" on a match result that has missing ingredients, so that I can get realistic substitutes for exactly those missing items.
21. As a CookWise user, I want AI substitutions to appear inside the result card with substitutes, amounts, and short notes, so that I do not lose my place in the list.
22. As a CookWise user, I want AI suggestions to be clearly labelled as advisory with an allergy and dietary warning, so that I do not treat them as authoritative.
23. As a CookWise user, I want an AI request to show a loading state and disable its button while it runs, so that I cannot fire duplicate requests accidentally.
24. As a CookWise user, I want repeated clicks for the same recipe and pantry to return a cached answer quickly without spending quota, so that exploring results is cheap.
25. As a CookWise user, I want the missing ingredients sent to the AI to be recomputed by the server from the stored recipe and my pantry, so that the AI cannot be misled by client-supplied data.
26. As a CookWise user, I want a complete match (nothing missing) to not offer swaps, so that the AI is only used when it adds value.
27. As a CookWise user, I want AI to never modify, save, or delete any recipe, so that the CSV remains under my control.
28. As a CookWise user, I want to paste free-form recipe text and have AI extract a structured title, ingredients, preparation time, servings, and steps, so that I can import recipes without retyping them.
29. As a CookWise user, I want extracted fields to open pre-filled in the Add Recipe form for review and editing, so that I can correct extraction mistakes before anything is saved.
30. As a CookWise user, I want missing preparation time or servings to be left blank rather than invented by the AI, so that I know which values I still must provide.
31. As a CookWise user, I want pasted text that is not a recipe to produce a clear, friendly error, so that I understand why import failed.
32. As a CookWise user, I want the import button disabled with an explanation when AI is not configured, so that unavailable features are obvious.
33. As a CookWise user, I want rate-limit, timeout, and upstream AI failures explained in plain language inside the UI, so that I can retry or continue without AI.
34. As a CookWise user, I want a malformed or unusable AI reply reported as a clear failure rather than partially rendered garbage, so that the interface stays trustworthy.
35. As a CookWise user, I want an error envelope with a stable machine-readable code and a human-readable message from every API endpoint, so that the frontend can handle failures consistently.
36. As a CookWise user, I want unsupported methods, unknown endpoints, malformed JSON, and oversized request bodies rejected with appropriate HTTP status codes, so that the server behaves predictably.
37. As a CookWise user, I want API keys read only by the Java server from the environment or a gitignored `.env` file, so that secrets never enter the browser, source control, or logs.
38. As a CookWise user, I want real environment variables to override `.env` values, so that a shell export can temporarily change configuration without editing files.
39. As a CookWise user, I want the default server port to be configurable and the server bound to loopback only, so that the app is reachable by me and not exposed to my local network.
40. As a CookWise user, I want the server to print its URL and try to open my default browser, so that starting the demo takes a single command.
41. As a CookWise user, I want startup storage errors (for example a malformed CSV record or an occupied port) reported clearly and the process to exit non-zero, so that I can fix the problem before the demo.
42. As a CookWise user, I want the existing CLI menu, `--demo` mode, and Swing viewer to keep working unchanged, so that nothing that was already graded or documented regresses.
43. As a CookWise user, I want the interface to remain usable at narrower laptop widths without horizontal scrolling, so that I can demo on any screen.
44. As a CookWise user, I want keyboard-accessible buttons, labeled inputs, focus handling in dialogs, and live status announcements, so that the UI is usable without a mouse.
45. As a CookWise user, I want all UI text in English and all assets served locally without external fonts or CDNs, so that the app looks and works the same offline.
46. As a student/grader, I want an offline automated smoke test suite that uses a fake AI client and a temporary CSV file, so that the API, validation, error mapping, and caching can be verified without an API key or internet.
47. As a student/grader, I want the README to document the new run command, configuration, AI features, exception hierarchy, HTTP status mapping, and test command, so that the defense is backed by written design decisions.

## Implementation Decisions

### Architecture and boundaries

- The browser GUI is a static single-page application (HTML + one CSS file + vanilla JavaScript ES modules) with no framework, no bundler, no npm, and no external network assets. All state lives in memory in the page and is re-fetched from the Java server after mutations.
- A new server source root, separate from the existing engine source and from the existing Swing source, contains two packages: an HTTP server layer and an AI integration layer. It compiles against the existing engine and a single vendored Gson jar; the engine source is not modified.
- The existing engine (`RecipeManager`, `IngredientMatcher`, `IngredientNormalizer`, `Recipe`, `MatchResult`, `RecipeRepository`, `FileRecipeRepository`, `CsvCodec`, `MemoryRepository`) remains the single source of truth for all recipe logic. Repository persistence continues to use the CSV file in the working directory, so starting the server from the project root shares the same data file as the CLI and Swing GUI.
- New packages created: `cookwise.server` (configuration, HTTP routing, static asset serving, JSON mapping, error handling) and `cookwise.ai` (AI client abstraction, Gemini client, AI service, AI exceptions, AI response types).
- Static assets live in a dedicated web folder at the project root and are served by the server at `/`; `/api/*` paths are reserved for JSON endpoints.
- The Swing folder and CLI are left untouched and still compile and run exactly as documented.

### Runtime configuration

- Configuration keys: `COOKWISE_AI_KEY` (optional secret), `COOKWISE_AI_MODEL` (defaults to `gemini-3.5-flash-lite` when absent or blank), and `COOKWISE_PORT` (defaults to `8080`). Port values must be integers from 1 to 65535; an invalid value is a startup configuration error.
- Configuration is loaded from an optional `.env` file in the working directory, then real process environment variables override matching keys. `.env` supports blank lines, `#` comments, and optional `KEY=VALUE` with surrounding single or double quotes trimmed.
- `.env` is gitignored; a committed `.env.example` documents the keys without secrets. The vendored Gson jar is explicitly re-included through a negation rule in `.gitignore` so the repository is self-contained after cloning.
- The server binds only to the loopback address. On startup it prints the URL and attempts to open the system default browser; failure to open the browser is non-fatal. A JVM shutdown hook stops the HTTP server.
- AI is considered configured only when `COOKWISE_AI_KEY` is non-blank. The status endpoint reports only the configured flag and model name.

### HTTP API contract

All API responses are JSON (`application/json; charset=utf-8`). Request bodies must be JSON objects where a body is expected. Endpoints:

| Method | Path | Behavior |
|---|---|---|
| GET | `/api/ai/status` | Returns `{configured, model}`; never returns the key. |
| GET | `/api/recipes` | Returns a JSON array of all recipes. With optional query parameter `title`, returns the engine's title-search results instead. Blank title query acts as no filter. |
| GET | `/api/recipes/{id}` | Returns one recipe or 404. |
| POST | `/api/recipes` | Validates `{title, ingredients, preparationTime, servings, steps}`, creates a `Recipe` through the existing constructor (auto-ID), saves via `RecipeManager.addRecipe`, returns 201 with the saved recipe. |
| PUT | `/api/recipes/{id}` | Validates the same body shape, updates through `RecipeManager.updateRecipe`, returns 200 with the updated recipe or 404 when the ID is unknown. |
| DELETE | `/api/recipes/{id}` | Deletes through `RecipeManager.deleteRecipe`; returns 204 with no body, or 404 when unknown. |
| POST | `/api/match` | Accepts `{ingredients}` as a comma-separated string; returns `{results: [{recipe, matchedCount, totalCount, coverage, missing, complete}]}` ordered exactly as the engine returns them. An empty/blank ingredient string is a 400 validation error. |
| POST | `/api/ai/swaps` | Accepts `{recipeId, ingredients}`; looks up the recipe (404 if unknown), recomputes the match with the existing matcher, rejects recipes with no missing items (400 `NO_MISSING_INGREDIENTS`), calls AI, caches successful results in memory keyed by recipe ID plus the normalized sorted pantry list, and returns `{recipeId, missing: [{ingredient, substitutes: [{substitute, amount, note}]}], tip, cached}`. |
| POST | `/api/ai/import` | Accepts `{text}` (non-blank, at most 20,000 characters); calls AI, returns `{title, ingredients, preparationTime, servings, steps}` where preparation time and servings are integers or `null` when not stated; saves nothing. |

- Recipe JSON shape: `{id, title, ingredients, preparationTime, servings, steps}` where ingredients and steps are arrays of strings and the numeric fields are integers.
- Validation for recipe create/update is performed in the server layer before constructing or mutating a `Recipe`, so field-level errors can be reported per field. Rules mirror the model: title non-blank; at least one non-blank ingredient; preparation time and servings must be JSON integers of at least 1; at least one non-blank step. String items are trimmed and blank items dropped. Errors return 400 with `fields` mapping field name to message.
- Error envelope for every API failure: `{"error": {"code": "...", "message": "...", "fields": {...}}}` where `fields` appears only for field-level validation failures. Codes include `VALIDATION_ERROR`, `INVALID_JSON`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `PAYLOAD_TOO_LARGE`, `AI_NOT_CONFIGURED`, `AI_UNUSABLE_RESPONSE`, `AI_RATE_LIMITED`, `AI_TIMEOUT`, `AI_UPSTREAM_ERROR`, `STORAGE_ERROR`, `CONFIGURATION_ERROR`, and `INTERNAL_ERROR`.
- Status mapping: 400 for validation, malformed JSON, and unknown recipe-less requests; 404 for unknown recipes, unknown `/api` paths, and missing static files; 405 for unsupported methods on known paths with an `Allow` header; 413 for oversized bodies; 422 when AI output is unusable (invalid JSON, schema violation, or "not a recipe"); 429 when the AI provider rate-limits or quota is exhausted; 502 for other upstream/network failures; 503 when AI is not configured; 504 for upstream timeouts; 500 for unexpected errors and storage failures. 204 responses have no body.
- Static asset requests support GET and HEAD; the root path serves the single-page HTML; content types are set for HTML, CSS, JavaScript, SVG, and common image types; path traversal outside the web folder is rejected with 404.
- Request bodies are decoded as UTF-8 and capped at 1 MiB; oversized bodies are rejected with 413.

### Exception-handling design (new code only)

- Checked AI exception hierarchy rooted at `AiException`: `AiNotConfiguredException`, `AiRequestException`, `AiTimeoutException` (extends `AiRequestException`), `AiRateLimitException` (extends `AiRequestException`), and `AiResponseFormatException`. Each carries a safe, human-readable message suitable for the client.
- The HTTP boundary owns a small set of checked API exceptions: `ValidationException` (with field map), `NotFoundException`, `BadRequestException` (for malformed JSON/query), and `PayloadTooLargeException`. Each handler declares what it throws; the central dispatcher catches exception categories in order (API exceptions, AI exceptions, storage runtime exceptions, any other runtime exception), converts them to the error envelope and status code, and logs only unexpected/server-side details.
- The Gemini HTTP client uses the JDK's `java.net.http.HttpClient` and has explicit connect and request timeouts. Non-2xx upstream responses are classified by status: rate limit/quota to `AiRateLimitException`, timeout to `AiTimeoutException`, authentication/other errors to `AiRequestException`. Interrupted waits restore the interrupt flag before throwing `AiRequestException`.
- All request bodies, HTTP response bodies, file streams, and readers are closed with try-with-resources or closed explicitly in `finally`. Error responses are written even when handlers throw; if writing fails the exchange is still closed.
- Stack traces and upstream response bodies are logged only on the server console. Client-facing messages never include the API key, stack traces, or raw upstream payloads.
- The existing engine's `IllegalStateException`/`UncheckedIOException` storage errors and boolean-returning methods are not refactored; at the HTTP boundary unexpected storage runtime exceptions map to 500 `STORAGE_ERROR` with a sanitized message. Existing CLI/Swing error behavior is unchanged.

### AI integration design

- AI access is abstracted behind a `AiClient` interface with one method: given a prompt and a response JSON schema, return the model's raw JSON text or throw an `AiException`. `GeminiClient` is the production implementation; tests use a fake implementation.
- `GeminiClient` calls the Gemini API's REST endpoint with the key in the `x-goog-api-key` header, requests JSON output constrained by the supplied schema, extracts the text payload from the first candidate/interaction output, and verifies it is non-blank before returning. The default model is `gemini-3.5-flash-lite`.
- `AiService` is constructed with an optional client (null when unconfigured) and exposes configuration status, swap suggestions, and recipe extraction. Both operations build prompts from engine data only, never from client-supplied missing-ingredient claims.
- Swaps prompt: give the recipe title, all recipe ingredients, the user's pantry list, and the server-computed missing ingredients; ask for one entry per missing ingredient with 1–3 realistic substitutes (favoring ingredients already in the pantry) each with substitute name, amount/ratio, and a short note; allow an empty substitute list when no reasonable swap exists; ask for one short overall tip. Response schema: `{missing: [{ingredient, substitutes: [{substitute, amount, note}]}], tip}`.
- Swaps validation: the reply must be a JSON object with a `missing` array and a string `tip`. Entries are normalized by matching ingredient names case-insensitively to the requested missing list; the service returns exactly the requested missing ingredients in order, using the AI entry where present and an empty substitute list where the model omitted one. Blank substitute names are dropped and lists capped at three per missing ingredient. Anything structurally unusable throws `AiResponseFormatException`.
- Import prompt: instruct the model to extract a recipe only from the supplied text; never invent ingredients, steps, or quantities; return `title`, `ingredients`, `steps`, preparation time and servings in whole minutes/servings as integers, using `0` when the text does not state them; set `isRecipe` to false when the text is not a recipe. Response schema: `{isRecipe, title, ingredients, preparationTimeMinutes, servings, steps}` with integer fields for time/servings.
- Import validation: non-object JSON, missing `isRecipe`, or `isRecipe: false` throws `AiResponseFormatException` (message that the text does not look like a recipe). Title, ingredients, and steps must be non-blank after trimming. Preparation time and servings: positive integer values are mapped to integers; `0` or negative maps to `null`; missing/non-numeric values are treated as `null` rather than failing the whole extraction (the form will require the user to fill them). No AI-extracted data is persisted by this endpoint.
- Swap caching: successful results only are stored in a thread-safe in-memory map keyed by recipe ID plus the normalized, sorted pantry list. Failures are never cached. A cached hit returns the stored response with `cached: true` and does not call the AI client.
- AI output remaining data (recipe text, prompts) is sent to Gemini only when the user explicitly triggers an AI action; nothing is sent on page load or during deterministic operations.

### Frontend design

- Single-page layout with a persistent header: CookWise wordmark and tagline, two navigation tabs (**My Recipes**, **Match**), and an AI status pill ("AI ready · model" or "AI off — no key") with a tooltip explaining `COOKWISE_AI_KEY`.
- **My Recipes** view: toolbar with title search field, "Import from text" button, and "+ Add recipe" button; main area split into a recipe table on the left and a detail panel on the right. Selecting a row shows full details and Edit/Delete actions. When the list is empty, an empty-state message is shown.
- Add/Edit form uses a native modal dialog with labeled fields: title (text), ingredients (textarea, one per line), preparation time (number, minimum 1, minutes), servings (number, minimum 1), steps (textarea, one per line). Client-side checks run before submission; server field errors are mapped back to the corresponding fields; the Save button shows a busy state while submitting. Successful save closes the dialog, refreshes the list, selects the saved recipe, and shows a brief confirmation.
- Delete uses a confirmation prompt showing the recipe title; successful delete refreshes the list and clears selection.
- Import flow uses a modal dialog with a large textarea, a short hint, a loading state on the Extract button, and inline errors. Extract is disabled with an explanation when AI is off. On success, the import dialog closes and the Add Recipe dialog opens pre-filled with extracted values, a notice that AI extracted the fields for review, and preparation time/servings left blank when not stated. The user must click Save to persist.
- **Match** view: a pantry form with a labeled text input ("Available ingredients, comma separated") and a Match button; Enter submits. On success, result cards are rendered in engine order: rank, recipe title, coverage percentage and progress bar, prep/servings meta, complete badge ("Ready to cook") or missing-ingredient chips and a "Suggest swaps" button. Zero results shows the engine-style guidance message.
- Swap interaction: each result card stores its own AI state (idle, loading, loaded, error). Clicking "Suggest swaps" disables that button, shows "Thinking…", and requests swaps using the pantry text captured when the match ran. The returned card lists each missing ingredient with its substitutes (substitute, amount, note) or a "no good substitute" line, the tip, and the advisory line "AI suggestion — check allergies and dietary needs." Errors render inline in the card with a retry path. Starting a new match clears swap state. When AI is off, the button is disabled with an explanatory title/label.
- All user-supplied, recipe, and AI-generated text is inserted with DOM text nodes (`textContent`), never via `innerHTML` string interpolation, to prevent markup injection.
- Visual direction: warm kitchen palette using CSS custom properties (cream background, charcoal ink, tomato accent, soft green for complete/ready states, amber accent for AI cards), a serif display face for headings with a system sans-serif body stack, rounded bordered cards, subtle shadows, no external fonts or images. A small inline/local favicon is served locally. Responsive breakpoints stack the recipe table and detail panel and wrap the header/actions on narrower screens.
- Accessibility: semantic landmarks/headings, real buttons, labels tied to inputs, visible focus styles, `aria-live` regions for toasts/status, native dialog focus trapping, `aria-busy` on loading controls, and keyboard-operable tabs and cards.
- Frontend is split into small ES modules: API wrapper with a typed error class and endpoint helpers, DOM helper for safe element creation, and view modules for recipes, importer, match/swaps, and app bootstrap.

### Dependencies and build

- One third-party dependency: Gson 2.15.0, downloaded from Maven Central into a `lib` folder at the project root, committed despite the generic jar ignore rule via an explicit negation entry.
- Build remains plain `javac` (release 21) with the Gson jar on the classpath, compiling engine and server source roots together into the existing output directory. Run uses `java` with the output directory and `lib/*` on the classpath. README documents both PowerShell and bash commands.
- No JUnit, no npm, no Gradle/Maven.

## Testing Decisions

- Good tests assert only external behavior: HTTP status codes, JSON response envelopes, persisted CSV through the public repository, and observable UI behavior. They do not assert private method names, internal cache data structures, prompt wording, or HTML internals.
- Primary seam: the HTTP server started on an ephemeral loopback port with a temporary CSV file and a fake `AiClient`. One seam covers CRUD, validation, matching, swaps caching, import, error mapping, status codes, and static serving, which keeps the number of test seams minimal.
- Secondary seam: the `AiClient` interface, implemented by a scripted fake in tests to return canned JSON or throw each `AiException` subtype deterministically with call counting.
- Gemini client seam: if tested, the client accepts an injectable base URL so a local JDK `HttpServer` stub can verify success extraction and mapping of upstream 429/500/timeout/malformed responses without real network access or an API key.
- Test runner: a plain-Java smoke test program (no JUnit) with a tiny assertion helper, runnable by one `java` command, that starts fresh fixtures per test group, prints pass/fail per test, and exits non-zero on any failure. Tests never touch the user's real `recipes.csv`.
- Areas tested: AI status without/with key; recipe list/get/create/update/delete success and failure paths; field validation messages and that invalid input never persists; title search; ingredient matching ordering and missing lists; swaps success, cache hit behavior, and every mapped AI failure status; import success, not-a-recipe, malformed AI output, blank/oversized input; static file serving and traversal protection; unknown API route and wrong method; malformed JSON and oversized body; startup configuration parsing (`.env` plus environment override and invalid port).
- Manual demo checklist complements automation: start via documented command, verify page loads in browser, perform CRUD, match, swaps with a real Gemini key, import, then stop and restart to confirm CSV persistence and cached behavior within a process.
- Prior art: none exists in the repository (no test folder today), so the plain-Java runner establishes the pattern of starting real components with temporary files and a fake AI boundary.

## Out of Scope

- Replacing, modifying, or deleting the existing CLI (`ConsoleUI`, `Main`) or the Swing viewer (`GuiMain`, `SwingUI`); they remain as-is.
- Refactoring the existing engine's boolean-return APIs, repository exception types, or domain classes.
- User accounts, authentication, multi-user support, or public hosting; the server is local-only and single-user.
- Selecting or letting the user supply an AI key or model from the browser; only server-side configuration is supported.
- Persisting AI suggestions, chat history, or imported drafts anywhere; swaps are cached in memory only and vanish on restart.
- Streaming AI responses token-by-token, multi-turn AI chat, or AI features beyond swaps and import.
- Editing recipes by hand in the CSV file, concurrent multi-process write coordination, or migrating storage away from CSV.
- Dark-mode theme toggle, localization beyond English, mobile-native layout, or any frontend framework/build tooling.
- Retry/backoff logic for AI rate limits or automatic fallback between AI providers.
- Automated browser/end-to-end UI tests.

## Further Notes

- Gemini API model availability and free-tier limits change; the default model is configurable via `COOKWISE_AI_MODEL`, and the README explains how to switch models if the default is retired. As of this spec, `gemini-3.5-flash-lite` is free of charge on the Gemini API Free tier and recommended for new projects, with `gemini-3.8-flash` as a stronger free-tier alternative.
- Gemini Free tier data may be used to improve Google's products; this is acceptable for the local course demo but should be mentioned when demonstrating AI features.
- Without an API key, the app still demonstrates complete GUI parity with the CLI and every deterministic matching/ranking rule. With a key, the demo should click Suggest swaps on a partial match (for example pantry "eggs, tomatoes" against "Tomato Egg Scramble" which is missing onions and salt) and import a short block of pasted recipe text, then point out the pre-filled form before saving.
- The exception-handling table in the README is part of the deliverable so the design is visible during defense: `AiNotConfiguredException` → 503 `AI_NOT_CONFIGURED`; `AiResponseFormatException` → 422 `AI_UNUSABLE_RESPONSE`; `AiRateLimitException` → 429 `AI_RATE_LIMITED`; `AiTimeoutException` → 504 `AI_TIMEOUT`; `AiRequestException` → 502 `AI_UPSTREAM_ERROR`; `ValidationException` → 400 `VALIDATION_ERROR` with `fields`; `NotFoundException` → 404 `NOT_FOUND`; malformed JSON → 400 `INVALID_JSON`; oversized body → 413 `PAYLOAD_TOO_LARGE`; wrong method → 405 `METHOD_NOT_ALLOWED`; storage runtime errors → 500 `STORAGE_ERROR`; unexpected errors → 500 `INTERNAL_ERROR`.
- The spec follows the agreed grilling decisions: Gemini free tier, server-side key with `.env` plus environment override, new-code-only exception handling, full CLI-parity web GUI, vanilla no-build frontend in `web/`, on-demand cached swaps, preview-before-save importer without invented numeric fields, vendored Gson jar, and plain-Java offline smoke tests.
