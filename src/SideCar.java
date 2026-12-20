import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class SideCar {

    private final String logFilePath;
    private final int port;

    public SideCar(int port, String nodeIdentifier) {
        this.port = port;
        Path logsDir = Paths.get("logs");
        if (!Files.exists(logsDir)) {
            try {
                Files.createDirectories(logsDir);
            } catch (IOException e) {
                System.err.println("Failed to create logs directory: " + e.getMessage());
            }
        }
        this.logFilePath = "logs/node_logs_" + nodeIdentifier + ".txt";
    }

    public void start() {
        new Thread(() -> {
            try {
                HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
                server.createContext("/log", new LogHandler(logFilePath));
                server.start();
                System.out.println("Logging sidecar started on port " + port + ", logging to " + logFilePath);
            } catch (IOException e) {
                System.err.println("Failed to start logging sidecar on port " + port + ": " + e.getMessage());
            }
        }).start();
    }

    public int getPort() {
        return port;
    }

    static class LogHandler implements HttpHandler {
        private final String logFilePath;

        public LogHandler(String logFilePath) {
            this.logFilePath = logFilePath;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String logMessage = new String(exchange.getRequestBody().readAllBytes());
            logToFile(logMessage);

            String response = "Log received";
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }

        private void logToFile(String message) {
            try {
                Path path = Paths.get(logFilePath);
                String timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                String logEntry = timestamp + " - " + message + System.lineSeparator();

                if (!Files.exists(path)) {
                    Files.createFile(path);
                }

                Files.write(path, logEntry.getBytes(), StandardOpenOption.APPEND);
            } catch (IOException e) {
                System.err.println("Failed to write log to file: " + e.getMessage());
            }
        }
    }
}