import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

public class Coordinator {

    public static List<String> proposers = new ArrayList<>();
    public static List<String> acceptors = new ArrayList<>();
    public static String learner;
    private static final Map<String, String> letterRanges = new HashMap<>();
    private static List<String> lines = new ArrayList<>();
    private static final Map<String, Long> nodeHeartbeats = new HashMap<>();
    private static final long HEARTBEAT_TIMEOUT = 60000;
    private static List<Process> nodeProcesses = new ArrayList<>();
    private static String roleOfFailedNode;

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8000), 0);
        server.createContext("/register", new RegisterHandler());
        server.createContext("/getAcceptors", new GetAcceptorsHandler());
        server.createContext("/getLearner", new GetLearnerHandler());
        server.createContext("/heartbeat", new HeartbeatHandler());
        server.createContext("/upload", new UploadHandler());

        startNode("8001"); // Proposer 1
        startNode("8002"); // Proposer 2
        startNode("8003"); // Acceptor 1
        startNode("8004"); // Acceptor 2
        startNode("8005"); // Learner
//        startNode("8006");

        server.start();
        System.out.println("Coordinator started on port 8000");
        checkNodeFailures();
    }

    static class RegisterHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String nodeAddress = exchange.getRequestURI().getQuery();
            String role = assignRole(nodeAddress);

            String response = "Assigned role: " + role;
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();

            // Introduce a delay to allow the new node to start its HTTP server
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            // Broadcast the system state after registering the new node
            broadcastSystemState();
        }
    }

    private static void startNode(String port) throws IOException {
        String command = String.format("java -cp out Node %s", port);
        String[] cmd = { "cmd", "/c", "start", "cmd", "/k", command };
        ProcessBuilder pb = new ProcessBuilder(cmd);
        Process process = pb.start();
        nodeProcesses.add(process);
    }


    private static String assignRole(String node) {
        if (roleOfFailedNode == null) {
            if (!proposers.contains(node) && proposers.size() < 2) {
                proposers.add(node);
                return "Proposer";
            } else if (!acceptors.contains(node) && acceptors.size() < 2) {
                acceptors.add(node);
                return "Acceptor";
            } else if (learner == null) {
                learner = node;
                return "Learner";
            }

            // After initial 2-2-1, maintain the 3-3-1 ratio
            int totalNodes = proposers.size() + acceptors.size() + (learner == null ? 0 : 1);

            if (totalNodes % 2 == 1) {
                proposers.add(node);
                return "Proposer";
            } else {
                acceptors.add(node);
                return "Acceptor";
            }
        }else{
            switch (roleOfFailedNode){
                case "Proposer":
                    proposers.add(node);
                    return "Proposer";
                case "Acceptor":
                    acceptors.add(node);
                    return "Acceptor";
                case "Learner":
                    learner = node;
                    return "Learner";
                default:
                    return "";
            }
        }
    }


    private static void broadcastSystemState() {
        StringBuilder systemState = new StringBuilder("System State:\n");
        systemState.append("Proposers: ").append(proposers.size()).append("\n");
        for (String proposer : proposers) {
            systemState.append(" - ").append(proposer).append("\n");
        }
        systemState.append("Acceptors: ").append(acceptors.size()).append("\n");
        for (String acceptor : acceptors) {
            systemState.append(" - ").append(acceptor).append("\n");
        }
        if (learner != null) {
            systemState.append("Learner: ").append(learner).append("\n");
        }

        System.out.println(systemState.toString());

        // Send system state to all nodes
        for (String proposer : proposers) {
            sendHttpRequest(proposer + "/systemState", "POST", systemState.toString());
        }
        for (String acceptor : acceptors) {
            sendHttpRequest(acceptor + "/systemState", "POST", systemState.toString());
        }
        if (learner != null) {
            sendHttpRequest(learner + "/systemState", "POST", systemState.toString());
        }
    }

    private static void sendHttpRequest(String url, String method, String body) {
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .method(method, HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            try {
                Thread.sleep(2000); // 2-second delay
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
            System.out.println("Response from " + url + ": " + response.body());
        } catch (Exception e) {
            System.err.println("Failed to send HTTP request to " + url + ": " + e.getMessage());
        }
    }

    private static void assignWorkloads() {
        letterRanges.clear();
        int proposerCount = proposers.size();
        int rangeSize = 26 / proposerCount;

        for (int i = 0; i < proposerCount; i++) {
            char start = (char) ('a' + i * rangeSize);
            char end = (char) ('a' + (i + 1) * rangeSize - 1);
            if (i == proposerCount - 1) {
                end = 'z';
            }
            letterRanges.put(proposers.get(i), start + "-" + end);
        }

        // Notify Proposers of their letter ranges
        for (String proposer : proposers) {
            sendHttpRequest(proposer + "/updateWorkload", "POST", letterRanges.get(proposer));
        }
    }

    static class GetAcceptorsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // Convert the list of acceptors to a string
            String response = String.join(",", acceptors);

            // Send the response
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    static class GetLearnerHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // Convert the list of acceptors to a string
            String response = learner;

            // Send the response
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    private static void loadFileContent(String filePath) throws IOException {
        if (filePath.endsWith(".txt")) {
            lines = Files.readAllLines(Paths.get(filePath));
        } else {
            throw new IllegalArgumentException("Unsupported file type");
        }
    }

    private static void multicastLines() {
        // Multicast each line to all Proposers
        for (String line : lines) {
            for (String proposer : proposers) {
                System.out.println("Sending line to: " + proposer);
                sendHttpRequest(proposer + "/receiveParagraph", "POST", line);
            }
        }
    }

    // Method to check for node failures based on heartbeat timeouts
    private static void checkNodeFailures() {
        new Thread(() -> {
            while (true) {
                try {
                    long currentTime = System.currentTimeMillis();

                    List<Map.Entry<String, Long>> entries = new ArrayList<>(nodeHeartbeats.entrySet());

                    for (Map.Entry<String, Long> entry : entries) {
                        String nodeAddress = entry.getKey();
                        long lastHeartbeatTime = entry.getValue();

                        if (currentTime - lastHeartbeatTime > HEARTBEAT_TIMEOUT) {
                            System.out.println("Node " + nodeAddress + " has failed (no heartbeat)");
                            handleNodeFailure(nodeAddress);
                            nodeHeartbeats.remove(nodeAddress);
                        }
                    }

                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    System.err.println("Failure detection thread interrupted: " + e.getMessage());
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    System.err.println("Error in failure detection: " + e.getMessage());
                }
            }
        }).start();
    }

    static class HeartbeatHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                String nodeAddress = new String(exchange.getRequestBody().readAllBytes());
                System.out.println("Received heartbeat from: " + nodeAddress);

                nodeHeartbeats.put(nodeAddress, System.currentTimeMillis());

                String response = "Heartbeat received";
                exchange.sendResponseHeaders(200, response.length());
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes());
                }
            } catch (Exception e) {
                System.err.println("Error processing heartbeat: " + e.getMessage());
                exchange.sendResponseHeaders(500, -1);
            }
        }
    }

    private static void handleNodeFailure(String nodeAddress) {
        if (proposers.contains(nodeAddress)) {
            System.out.println("Proposer " + nodeAddress + " has failed. Reassigning workload and restarting node...");
            proposers.remove(nodeAddress);
            roleOfFailedNode = "Proposer";
            restartNode(nodeAddress, "Proposer");
        } else if (acceptors.contains(nodeAddress)) {
            System.out.println("Acceptor " + nodeAddress + " has failed. Reassigning tasks and restarting node...");
            acceptors.remove(nodeAddress);
            roleOfFailedNode = "Acceptor";
            restartNode(nodeAddress, "Acceptor");
        } else if (learner.equals(nodeAddress)) {
            System.out.println("Learner " + nodeAddress + " has failed. Electing a new Learner and restarting node...");
            learner = null;
            roleOfFailedNode = "Learner";
            restartNode(nodeAddress, "Learner");
        }
    }

    // Method to restart a failed node
    private static void restartNode(String nodeAddress, String role) {
        try {
            int port = Integer.parseInt(nodeAddress.split(":")[2]);

            String command = String.format("java -cp out Node %s", port);
            String[] cmd = { "cmd", "/c", "start", "cmd", "/k", command };

            Process killProcess = Runtime.getRuntime().exec(
                    "cmd /c netstat -ano | findstr :" + (port+100) + " && taskkill /F /PID " + (port+100));
            killProcess.waitFor();

            ProcessBuilder processBuilder = new ProcessBuilder(cmd);
            processBuilder.inheritIO();
            Process process = processBuilder.start();

            System.out.println("Restarted " + role + " node on port " + port);
        } catch (Exception e) {
            System.err.println("Failed to restart node " + nodeAddress + ": " + e.getMessage());
        }
    }

    static class UploadHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            System.out.println("Clearing previous counts...");
            try {
                HttpClient client = HttpClient.newHttpClient();
                HttpRequest clearRequest = HttpRequest.newBuilder()
                        .uri(URI.create("http://localhost:" + learner.split(":")[2] + "/clearCounts"))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build();

                HttpResponse<String> clearResponse = client.send(clearRequest,
                        HttpResponse.BodyHandlers.ofString());
                System.out.println("Clear response: " + clearResponse.statusCode());
            } catch (Exception e) {
                System.err.println("Failed to clear counts: " + e.getMessage());
            }

            assignWorkloads();
            if ("POST".equals(exchange.getRequestMethod())) {
                InputStream fileStream = exchange.getRequestBody();
                String fileContent = new String(fileStream.readAllBytes());
                System.out.println("Received file of content: " + fileContent);

                // Save the file content to a temporary file or process it directly
                String filePath = "C:\\Users\\User\\IdeaProjects\\DC\\src\\uploaded_paragraph.txt";
                Files.write(Paths.get(filePath), fileContent.getBytes());

                loadFileContent(filePath);

                // Multicast the lines to Proposers
                multicastLines();

                String response = "File uploaded and processed successfully!";
                exchange.sendResponseHeaders(200, response.length());
                OutputStream os = exchange.getResponseBody();
                os.write(response.getBytes());
                os.close();
            } else {
                exchange.sendResponseHeaders(405, -1); // Method Not Allowed
            }
        }
    }
}