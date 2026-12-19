package com.carmatch.email;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

/**
 * Talks to the Google Apps Script relay (tools/email-relay/Code.gs).
 *
 * Apps Script runs the script, then answers the POST with a redirect to a one-time address that
 * holds the result. The redirect is followed by hand: only to Google's result server, with a GET,
 * and without the secret. The URL, the secret and the request are never logged.
 */
public class EmailRelayClient {

    private static final String RESULT_HOST = "script.googleusercontent.com";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient http; // must not follow redirects by itself
    private final URI url;
    private final String secret;

    public EmailRelayClient(RestClient http, URI url, String secret) {
        this.http = http;
        this.url = url;
        this.secret = secret;
    }

    /** Sends the request plus the secret. Returns the answer if it has the expected code, otherwise throws. */
    public JsonNode call(Map<String, String> request, String expectedCode) {
        Map<String, String> body = new HashMap<>(request);
        body.put("secret", secret);

        JsonNode answer = parse(exchange(body));
        String code = answer.path("code").asText("");
        if (answer.path("ok").asBoolean(false) && code.equals(expectedCode)) {
            return answer;
        }
        throw explain(code);
    }

    private byte[] exchange(Map<String, String> body) {
        try {
            ResponseEntity<byte[]> response = http.post().uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toEntity(byte[].class);
            if (response.getStatusCode().is3xxRedirection()) {
                response = http.get().uri(resultAddress(response)).retrieve().toEntity(byte[].class);
                if (response.getStatusCode().is3xxRedirection()) {
                    throw badDeployment("the relay redirected twice");
                }
            }
            return response.getBody();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status >= 500 || status == 429) {
                throw unavailable("Google answered " + status);
            }
            throw badDeployment("Google answered " + status);
        } catch (RestClientException e) {
            throw unavailable("timeout or network error");
        }
    }

    // Anything else is wrong. A login page, for example, means access is not set to "Anyone".
    private static URI resultAddress(ResponseEntity<?> response) {
        URI location;
        try {
            location = response.getHeaders().getLocation();
        } catch (IllegalArgumentException e) {
            location = null;
        }
        if (location == null || !"https".equals(location.getScheme()) || !RESULT_HOST.equals(location.getHost())) {
            throw badDeployment("the relay redirected somewhere unexpected");
        }
        return location;
    }

    private static JsonNode parse(byte[] body) {
        try {
            JsonNode answer = body == null ? null : JSON.readTree(body);
            if (answer != null && answer.isObject()) {
                return answer;
            }
        } catch (Exception e) {
            // falls through: Google shows an HTML page when it has a problem itself
        }
        throw unavailable("the answer was not JSON");
    }

    private static EmailSendException explain(String code) {
        return switch (code) {
            case "AUTH_FAILED" -> new EmailSendException(EmailSendException.AUTH_FAILED,
                    "EMAIL_RELAY_SECRET is not the same as RELAY_SECRET in the script.", false);
            case "QUOTA_EXCEEDED" -> new EmailSendException(EmailSendException.QUOTA_EXCEEDED,
                    "the Gmail account has no emails left for today.", false);
            case "NOT_CONFIGURED" -> new EmailSendException(EmailSendException.NOT_CONFIGURED,
                    "the script property RELAY_SECRET is missing or too short.", false);
            case "BAD_REQUEST", "TOO_LARGE", "INVALID_RECIPIENT", "INVALID_CODE" ->
                    new EmailSendException(EmailSendException.REJECTED,
                            "the relay refused the request (" + code + ").", false);
            case "INTERNAL" -> unavailable("the script failed, see Executions in Apps Script");
            default -> badDeployment("unexpected answer, the deployed script may be an old version");
        };
    }

    private static EmailSendException unavailable(String reason) {
        return new EmailSendException(EmailSendException.UNAVAILABLE, reason + ".", true);
    }

    private static EmailSendException badDeployment(String reason) {
        return new EmailSendException(EmailSendException.BAD_DEPLOYMENT,
                reason + ". Check the /exec URL and that access is \"Anyone\".", false);
    }
}
