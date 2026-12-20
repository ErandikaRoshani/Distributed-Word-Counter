import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;

public class Node {

    public static String nodeAddress;
    private static String role;
    public static List<String> fetchedAcceptors = new ArrayList<>();
    private static SideCar sideCar; // Each node has its own logging sidecar

    public static void main(String[] args) throws IOException, InterruptedException {
        int port = Integer.parseInt(args[0]);
        nodeAddress = "http://localhost:" + port;

        // Start the logging sidecar for each node
        sideCar = new SideCar(port+100, "node_" + port);
        sideCar.start();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/systemState", new SystemStateHandler());
        server.createContext("/updateWorkload", new Proposer.UpdateWorkloadHandler());
        server.createContext("/receiveParagraph", new Proposer.ReceiveParagraphHandler());
        server.createContext("/validate", new Acceptor.ValidateHandler());
        server.createContext("/shareResult", new Acceptor.ShareResultHandler());
        server.createContext("/aggregate", new Learner.AggregateHandler());
        server.createContext("/getResults", new Learner.GetResultsHandler());
        server.createContext("/clearCounts", new Learner.ClearCountsHandler());
        server.start();
        System.out.println("Node started on port " + port);
        log("Node started on port " + port);
        startHeartbeat();
        registerWithCoordinator();

    }

    private static void registerWithCoordinator() throws IOException, InterruptedException {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8000/register?" + nodeAddress))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        try {
            Thread.sleep(3000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        role = response.body().split(": ")[1];
        System.out.println("Assigned role: " + role);
        log("Assigned role: " + role);
    }

    static class SystemStateHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "Node Address: " + nodeAddress + ", Role: " + role;
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    public static void fetchAcceptors() throws IOException, InterruptedException {
        fetchedAcceptors.clear();
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8000/getAcceptors"))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        // Parse the response and update the list of acceptors
        String[] acceptorList = response.body().split(",");
        for (String acceptor : acceptorList) {
            if (!acceptor.isEmpty()) {
                fetchedAcceptors.add(acceptor);
            }
        }
        log("Fetched acceptors: " + fetchedAcceptors);
    }

    public static void sendHttpRequest(String url, String method, String body) {
        try {

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .method(method, HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            System.out.println("Response from " + url + ": " + response.body());
            log("Response from " + url + ": " + response.body());
        } catch (Exception e) {
            log("Failed to send HTTP request to " + url + ": " + e.getMessage());
        }
    }

    public static void startHeartbeat() {
        new Thread(() -> {
            while (true) {
                try {
                    HttpClient client = HttpClient.newHttpClient();
                    HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:8000/heartbeat"))
                            .POST(HttpRequest.BodyPublishers.ofString(nodeAddress))
                            .build();
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                    log("Heartbeat sent: " + response.body());
                    Thread.sleep(5000); // Send heartbeat every 5 seconds
                } catch (Exception e) {
                    log("Failed to send heartbeat: " + e.getMessage());
                }
            }
        }).start();
    }

    public static void log(String message) {
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + sideCar.getPort() + "/log"))
                    .POST(HttpRequest.BodyPublishers.ofString(message))
                    .build();
            client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            log("Failed to send log message: " + e.getMessage());
        }
    }
}
