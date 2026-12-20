import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.util.*;

public class Proposer {

    private static String letterRange;
    private static String paragraph;

    public Proposer() {
        // Constructor
    }

    public static class UpdateWorkloadHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            letterRange = new Scanner(exchange.getRequestBody()).useDelimiter("\\A").next();
            String response = "Letter range updated to: " + letterRange;
            System.out.println(response);
            Node.log(response);
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    public static class ReceiveParagraphHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            paragraph = new Scanner(exchange.getRequestBody()).useDelimiter("\\A").next();
            System.out.println(paragraph);
            Node.log(paragraph);
            Map<String, Map<String, Integer>> wordCounts = countWords();

            new Thread(() -> {
                try {
                    Node.fetchAcceptors();

                    // Send results to Acceptors
                    for (String acceptor : Node.fetchedAcceptors) {
                        System.out.println("Sending result to: " + acceptor);
                        Node.log("Sending result to: " + acceptor);
                        Node.sendHttpRequest(acceptor + "/validate", "POST", wordCounts.toString());
                    }
                } catch (Exception e) {
                    System.err.println("Error fetching acceptors: " + e.getMessage());
                }
            }).start();

            String response = "Words counted: " + wordCounts.toString();
            System.out.println(response);
            Node.log(response);
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    private static Map<String, Map<String, Integer>> countWords() {
        Map<String, Map<String, Integer>> wordCounts = new HashMap<>();
        String[] words = paragraph.split(" ");
        for (String word : words) {
            if (word.length() > 0) {
                String startingLetter = String.valueOf(word.charAt(0)).toLowerCase();
                if (isInRange(startingLetter.charAt(0))) {
                    wordCounts.putIfAbsent(startingLetter, new HashMap<>());
                    wordCounts.get(startingLetter).put(word, wordCounts.get(startingLetter).getOrDefault(word, 0) + 1);
                }
            }
        }
        return wordCounts;
    }

    private static boolean isInRange(char startingLetter) {
        char start = letterRange.charAt(0);
        char end = letterRange.charAt(2);
        return startingLetter >= start && startingLetter <= end;
    }

}