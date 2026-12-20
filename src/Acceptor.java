import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class Acceptor{
    private static Map<String, Map<String, Integer>> acceptorResults = new ConcurrentHashMap<>();    private static String fetchedLearner;
    public static List<String> fetchedAcceptors = new ArrayList<>();


    public static class ValidateHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String requestBody = new String(exchange.getRequestBody().readAllBytes());
            System.out.println("Received result for validation: " + requestBody);
            Node.log("Received result for validation: " + requestBody);
            String nodeAddress = Node.nodeAddress;
            acceptorResults.computeIfAbsent(nodeAddress, k -> new ConcurrentHashMap<>())
                    .put(requestBody, acceptorResults.get(nodeAddress).getOrDefault(requestBody, 0) + 1);
            new Thread(() -> {
                try {
                    fetchAcceptors();
                    // Send the result to all other acceptors
                    for (String acceptor : fetchedAcceptors) {
                        if (!acceptor.equals(Node.nodeAddress)) {
                            Node.sendHttpRequest(acceptor + "/shareResult", "POST", requestBody +":"+ Node.nodeAddress);
                        }
                    }
                } catch (Exception e) {
                    System.err.println("Error fetching acceptors: " + e.getMessage());
                    Node.log("Error fetching acceptors: " + e.getMessage());
                }
            }).start();

            new Thread(() -> {
                try {
                    fetchLearner();
                } catch (Exception e) {
                    System.err.println("Error fetching learner: " + e.getMessage());
                    Node.log("Error fetching learner: " + e.getMessage());
                }
            }).start();

            String response = "Result received and shared with other acceptors";
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    public static class ShareResultHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String requestBody = new String(exchange.getRequestBody().readAllBytes());
            String[] parts = requestBody.split(":", 2);
            String receivedRequestBody = parts[0];
            String receivedNodeAddress = parts[1];
            acceptorResults.computeIfAbsent(receivedNodeAddress, k -> new ConcurrentHashMap<>())
                    .put(receivedRequestBody, acceptorResults.get(receivedNodeAddress).getOrDefault(receivedRequestBody, 0) + 1);

            if (acceptorResults.size() == fetchedAcceptors.size()) {
                boolean isValid = compareResults();

                // Notify the learner of the final validation result
                if (fetchedLearner != null && isValid) {
                    Node.sendHttpRequest(fetchedLearner + "/aggregate", "POST", acceptorResults.toString());
                    acceptorResults.clear();
                }

                String response = "Result received from " + receivedNodeAddress;
                exchange.sendResponseHeaders(200, response.length());
                OutputStream os = exchange.getResponseBody();
                os.write(response.getBytes());
                os.close();
            }
        }

        private boolean compareResults() {
            // Count how many times each result appears across all nodes
            Map<Integer, Integer> resultCounts = new HashMap<>();
            for (Map<String, Integer> nodeResults : acceptorResults.values()) {
                for (Integer result : nodeResults.values()) {
                    resultCounts.put(result, resultCounts.getOrDefault(result, 0) + 1);
                }
            }

            // Check if any result appears 2 or more times
            for (Map.Entry<Integer, Integer> entry : resultCounts.entrySet()) {
                if (entry.getValue() >= 2) {
                    return true;
                }
            }
            return false;
        }
    }

    private static void fetchLearner() throws IOException, InterruptedException {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8000/getLearner"))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        fetchedLearner = response.body();

        System.out.println("Fetched learner: " + fetchedLearner);
        Node.log("Fetched learner: " + fetchedLearner);
    }

    public static void fetchAcceptors() throws IOException, InterruptedException {
        fetchedAcceptors.clear();
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8000/getAcceptors"))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        String[] acceptorList = response.body().split(",");
        for (String acceptor : acceptorList) {
            if (!acceptor.isEmpty() && !fetchedAcceptors.contains(acceptor)) {
                fetchedAcceptors.add(acceptor);
            }
        }
        System.out.println("Fetched acceptors: " + fetchedAcceptors);
        Node.log("Fetched acceptors: " + fetchedAcceptors);
    }
}
