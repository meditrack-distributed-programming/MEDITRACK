package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.query.ReadModelUnavailableException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The few HTTP calls that MS-03 makes to OpenSearch, with the JDK client: it waits at most the
 * connect and request times of the settings. Anything that goes wrong is {@link
 * ReadModelUnavailableException}; its message never repeats the request or the answer, which can
 * contain what a person searched for.
 */
final class OpenSearchHttp {

    private final HttpClient client;
    private final JsonMapper json;
    private final ReadModelProperties properties;

    OpenSearchHttp(ReadModelProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
        this.client = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
    }

    /** Sends a request and returns the answer as JSON; a body of {@code null} sends none. */
    JsonNode call(String method, String path, Object body) {
        HttpResponse<String> response = send(method, path, body);
        if (response.statusCode() / 100 != 2) {
            throw new ReadModelUnavailableException(
                    "OpenSearch answered " + response.statusCode() + " to " + method, null);
        }
        return response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
    }

    /** True when OpenSearch answers 2xx to the request, false when it answers 404. */
    boolean exists(String path) {
        HttpResponse<String> response = send("HEAD", path, null);
        if (response.statusCode() == 404) {
            return false;
        }
        if (response.statusCode() / 100 != 2) {
            throw new ReadModelUnavailableException("OpenSearch answered " + response.statusCode() + " to HEAD", null);
        }
        return true;
    }

    private HttpResponse<String> send(String method, String path, Object body) {
        try {
            HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
            HttpRequest request = HttpRequest.newBuilder(URI.create(base() + path))
                    .timeout(properties.requestTimeout())
                    .header("Content-Type", "application/json")
                    .method(method, publisher)
                    .build();
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ReadModelUnavailableException(
                    "OpenSearch is not reachable: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ReadModelUnavailableException("Interrupted while waiting for OpenSearch", e);
        } catch (IllegalArgumentException e) {
            // A wrong address in the settings: the same answer as an unreachable server
            throw new ReadModelUnavailableException("The address of OpenSearch is not valid", e);
        }
    }

    private String base() {
        if (!properties.searchConfigured()) {
            throw new ReadModelUnavailableException("OpenSearch is not configured", null);
        }
        String url = properties.opensearchUrl();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
