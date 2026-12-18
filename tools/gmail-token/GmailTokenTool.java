import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.Console;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One-time local tool: gets the GMAIL_REFRESH_TOKEN for the account that sends CarMatch's emails.
 * It is not part of the app: Maven and the Docker image only see pom.xml and src.
 *
 * Run it from the project folder, in your own terminal:
 *     java tools\gmail-token\GmailTokenTool.java
 *
 * The client secret is typed without being shown. The refresh token is printed once and not saved.
 */
public class GmailTokenTool {

    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String SCOPE = "https://www.googleapis.com/auth/gmail.send";

    public static void main(String[] args) throws Exception {
        Console console = System.console();
        if (console == null) {
            fail("Run this in a normal PowerShell window, so the secret can be typed without being shown.");
        }
        String clientId = console.readLine("Client ID: ").trim();
        String clientSecret = new String(console.readPassword("Client secret (not shown while you type): ")).trim();
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            fail("Both values are needed.");
        }

        String state = randomText();        // proves the answer belongs to the request we made
        String codeVerifier = randomText(); // PKCE: proves the program redeeming the code is the one that asked
        CompletableFuture<Map<String, String>> answer = new CompletableFuture<>();

        // Port 0 = any free port. Loopback only, so other computers cannot reach it.
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> receive(exchange, state, answer));
        server.start();

        Map<String, String> result = Map.of();
        String redirectUri = "http://127.0.0.1:" + server.getAddress().getPort();
        try {
            Map<String, String> query = new LinkedHashMap<>();
            query.put("client_id", clientId);
            query.put("redirect_uri", redirectUri);
            query.put("response_type", "code");
            query.put("scope", SCOPE);
            query.put("access_type", "offline"); // ask for a refresh token
            query.put("prompt", "consent");      // ... every time, not only the first
            query.put("state", state);
            query.put("code_challenge", sha256(codeVerifier));
            query.put("code_challenge_method", "S256");
            openBrowser(AUTH_URL + "?" + form(query));

            System.out.println("Waiting up to 5 minutes for you to approve access in the browser...");
            result = answer.get(5, TimeUnit.MINUTES);
        } catch (TimeoutException e) {
            fail("No answer within 5 minutes. Run the tool again.");
        } finally {
            server.stop(1); // gives the browser a second to receive the final page
        }
        if (!result.containsKey("code")) {
            fail("Google did not give access: " + result.getOrDefault("error", "unknown error"));
        }

        Map<String, String> exchange = new LinkedHashMap<>();
        exchange.put("grant_type", "authorization_code");
        exchange.put("code", result.get("code"));
        exchange.put("client_id", clientId);
        exchange.put("client_secret", clientSecret);
        exchange.put("redirect_uri", redirectUri);
        exchange.put("code_verifier", codeVerifier);
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(TOKEN_URL))
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form(exchange)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            fail("Google refused the exchange: " + response.statusCode() + " " + jsonText(response.body(), "error"));
        }
        if (!jsonText(response.body(), "scope").contains(SCOPE)) {
            fail("The permission to send email was not granted. Run the tool again and allow it.");
        }
        String refreshToken = jsonText(response.body(), "refresh_token");
        if (refreshToken.isEmpty()) {
            fail("Google sent no refresh token. Run the tool again.");
        }

        System.out.println();
        System.out.println("Refresh token (this is a password: put it in .env, never in chat or Git):");
        System.out.println();
        System.out.println(refreshToken);
        System.out.println();
        System.out.println("Once it is saved, close this window.");
    }

    private static void receive(HttpExchange exchange, String state,
                                CompletableFuture<Map<String, String>> answer) throws IOException {
        Map<String, String> query = new LinkedHashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        for (String pair : raw == null ? new String[0] : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            query.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
        }
        // Ignores favicon requests and anything that does not carry our state.
        boolean ours = state.equals(query.get("state"));
        byte[] page = (ours ? "Done. You can close this tab and return to the terminal." : "Not found.")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(ours ? 200 : 404, page.length);
        exchange.getResponseBody().write(page);
        exchange.close();
        if (ours) {
            answer.complete(query);
        }
    }

    private static void openBrowser(String url) {
        try {
            Desktop.getDesktop().browse(URI.create(url));
            System.out.println("Your browser should open. If it does not, open this address yourself:");
        } catch (Exception | LinkageError e) {
            System.out.println("Open this address in your browser:");
        }
        System.out.println();
        System.out.println(url);
        System.out.println();
    }

    private static String randomText() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String text) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    }

    private static String form(Map<String, String> values) {
        return values.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    // Enough for Google's flat answer, and it keeps this tool free of libraries.
    private static String jsonText(String json, String name) {
        Matcher matcher = Pattern.compile("\"" + name + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return matcher.find() ? matcher.group(1).replace("\\/", "/") : "";
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(1);
    }
}
