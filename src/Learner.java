import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Learner{
    private static Map<String, Map<String, Integer>> finalCounts = new HashMap<>();

    static class AggregateHandler implements HttpHandler {
        @Override
        public synchronized void handle(HttpExchange exchange) throws IOException {
            String result = new Scanner(exchange.getRequestBody()).useDelimiter("\\A").next();
            Map<String, Map<String, Integer>> resultMap = parseResult(result);

            // Aggregate results
            for (Map.Entry<String, Map<String, Integer>> entry : resultMap.entrySet()) {
                String startingLetter = entry.getKey();
                finalCounts.putIfAbsent(startingLetter, new HashMap<>());

                for (Map.Entry<String, Integer> wordEntry : entry.getValue().entrySet()) {
                    String word = wordEntry.getKey();
                    int count = wordEntry.getValue();

                    finalCounts.get(startingLetter).merge(word, count, Integer::sum);
                }
            }

            System.out.println("Final Word Counts:");
            for (Map.Entry<String, Map<String, Integer>> entry : finalCounts.entrySet()) {
                String startingLetter = entry.getKey();
                Map<String, Integer> words = entry.getValue();
                int count = words.size();
                System.out.println(startingLetter.toUpperCase() + ": " + count + " - " + words.keySet());
            }

            String response = "Result aggregated: " + result;
            exchange.sendResponseHeaders(200, response.length());
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        }
    }

    private static Map<String, Map<String, Integer>> parseResult(String result) {
        Map<String, Map<String, Integer>> parsedResult = new HashMap<>();

        // Remove the outermost curly braces
        result = result.substring(1, result.length() - 1);

        // Pattern to match sets like a={apple=1, ant=1, aid=1}
        Pattern setPattern = Pattern.compile("([a-zA-Z])=\\{([^}]+)\\}");
        Matcher setMatcher = setPattern.matcher(result);

        // Find all sets and process them
        while (setMatcher.find()) {
            String startingLetter = setMatcher.group(1);
            String wordCountsString = setMatcher.group(2);

            // Split the word counts into individual word=count pairs
            String[] wordCountPairs = wordCountsString.split(", ");
            for (String pair : wordCountPairs) {
                String[] keyValue = pair.split("=");
                if (keyValue.length == 2) {
                    String word = keyValue[0];
                    int count = Integer.parseInt(keyValue[1]);

                    // Add the word and its count to the parsed result
                    parsedResult.computeIfAbsent(startingLetter, k -> new HashMap<>())
                            .merge(word, count, Integer::sum);
                }
            }
        }

        return parsedResult;
    }

    static class GetResultsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (finalCounts.isEmpty()) {
                exchange.sendResponseHeaders(202, -1);
                return;
            }

            String jsonResponse = convertToJson(finalCounts);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jsonResponse.getBytes().length);
            OutputStream os = exchange.getResponseBody();
            os.write(jsonResponse.getBytes());
            os.close();
        }
    }

    private static String convertToJson(Map<String, Map<String, Integer>> counts) {
        StringBuilder json = new StringBuilder("{");
        for (Map.Entry<String, Map<String, Integer>> entry : counts.entrySet()) {
            if (json.length() > 1) {
                json.append(",");
            }
            json.append("\"").append(entry.getKey()).append("\":{");

            Map<String, Integer> words = entry.getValue();
            boolean firstWord = true;
            for (Map.Entry<String, Integer> wordEntry : words.entrySet()) {
                if (!firstWord) {
                    json.append(",");
                }
                json.append("\"").append(wordEntry.getKey()).append("\":").append(wordEntry.getValue());
                firstWord = false;
            }
            json.append("}");
        }
        json.append("}");
        return json.toString();
    }

    static class ClearCountsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                Learner.clearCounts();
                String response = "Counts successfully cleared";
                exchange.sendResponseHeaders(200, response.length());
                exchange.getResponseBody().write(response.getBytes());
            } catch (Exception e) {
                String error = "Failed to clear counts: " + e.getMessage();
                exchange.sendResponseHeaders(500, error.length());
                exchange.getResponseBody().write(error.getBytes());
            } finally {
                exchange.close();
            }
        }
    }

    public static synchronized void clearCounts() {
        finalCounts = new HashMap<>();
        System.out.println("Word counts cleared - new empty map created");
    }
}
