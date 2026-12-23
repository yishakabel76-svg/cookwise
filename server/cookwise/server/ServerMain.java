package cookwise.server;

import cookwise.ai.AiService;
import cookwise.ai.GeminiClient;
import cookwise.repository.FileRecipeRepository;
import cookwise.service.RecipeManager;
import java.awt.Desktop;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.BindException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Starts the CookWise web GUI: loads configuration, opens the shared
 * {@code recipes.csv} through the existing engine, starts the HTTP server on
 * loopback, prints the URL, and tries to open the default browser.
 */
public final class ServerMain {
    private static final Path DOT_ENV_FILE = Path.of(".env");
    private static final Path WEB_ROOT = Path.of("web");
    private static final Path RECIPES_FILE = Path.of("recipes.csv");

    private ServerMain() {
    }

    public static void main(String[] args) {
        int port = AppConfig.DEFAULT_PORT;
        try {
            AppConfig config = AppConfig.load(DOT_ENV_FILE, System.getenv());
            port = config.port();
            if (!Files.isDirectory(WEB_ROOT)) {
                throw new ConfigurationException("Web assets folder not found: " + WEB_ROOT.toAbsolutePath()
                        + ". Start the server from the cookwise project root.");
            }
            RecipeManager manager = new RecipeManager(new FileRecipeRepository(RECIPES_FILE));
            AiService aiService = buildAiService(config);
            RunningServer running = new CookWiseServer(manager, aiService, WEB_ROOT).start(port);
            String url = "http://" + CookWiseServer.LOOPBACK_HOST + ":" + running.port() + "/";
            System.out.println("CookWise web GUI: " + url);
            System.out.println("Storage: " + manager.getStorageName());
            System.out.println(aiService.isConfigured()
                    ? "AI: ready (model " + aiService.getModel() + ")"
                    : "AI: off (set COOKWISE_AI_KEY in .env or the environment to enable swaps and import)");
            Runtime.getRuntime().addShutdownHook(new Thread(running::close, "cookwise-shutdown"));
            openBrowser(url);
            running.await();
            running.close();
        } catch (ConfigurationException e) {
            fail("Configuration error: " + e.getMessage());
        } catch (BindException e) {
            fail("Could not start the server: port " + port
                    + " is already in use. Set COOKWISE_PORT to another port and try again.");
        } catch (IllegalStateException e) {
            fail("Storage error: " + e.getMessage()
                    + "\nFix the data file and start again; it has not been modified.");
        } catch (UncheckedIOException e) {
            fail("Storage error: " + e.getMessage());
        } catch (IOException e) {
            fail("Could not start the server: " + e.getMessage());
        } catch (RuntimeException e) {
            fail("Could not start the server: unexpected error: " + e);
        }
    }

    private static AiService buildAiService(AppConfig config) {
        if (!config.aiConfigured()) {
            return AiService.unconfigured(config.aiModel());
        }
        return AiService.configured(new GeminiClient(config.aiKey(), config.aiModel()), config.aiModel());
    }

    private static void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception e) {
            // Opening the browser is a convenience only; never fatal.
            System.err.println("Could not open a browser automatically. Open " + url + " manually.");
        }
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(1);
    }
}
