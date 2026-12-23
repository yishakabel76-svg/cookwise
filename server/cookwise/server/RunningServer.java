package cookwise.server;

import com.sun.net.httpserver.HttpServer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/** A started CookWise server bound to a loopback port. Closing it is idempotent. */
public final class RunningServer implements AutoCloseable {
    private final HttpServer httpServer;
    private final ExecutorService executor;
    private final int port;
    private final CountDownLatch closed = new CountDownLatch(1);
    private final AtomicBoolean closing = new AtomicBoolean(false);

    RunningServer(HttpServer httpServer, ExecutorService executor, int port) {
        this.httpServer = httpServer;
        this.executor = executor;
        this.port = port;
    }

    /** The actual bound port (useful when started with port 0). */
    public int port() {
        return port;
    }

    /** Blocks until {@link #close()} is called. */
    public void await() {
        try {
            closed.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        if (closing.compareAndSet(false, true)) {
            try {
                httpServer.stop(0);
            } finally {
                executor.shutdownNow();
                closed.countDown();
            }
        }
    }
}
