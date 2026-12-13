package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.query.ReadModelUnavailableException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The indexes of the read model. The queries use an alias ({@code referrals}) that points to one
 * index, so a rebuild can fill a new index on the side and then move the alias in one atomic step:
 * the queries never see a half-built index.
 */
final class ReadModelIndexes {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private final OpenSearchHttp http;
    private final JsonMapper json;
    private final String alias;
    private final String definition;

    ReadModelIndexes(OpenSearchHttp http, JsonMapper json, String alias) {
        this.http = http;
        this.json = json;
        this.alias = alias;
        this.definition = readDefinition();
    }

    String alias() {
        return alias;
    }

    /**
     * Creates the first index, with the alias, when the alias does not exist yet. The first index has
     * a fixed name, so two tasks that start at the same time do not create two indexes: the second
     * one finds it and only adds the alias, which is harmless to repeat.
     */
    void ensureAlias() {
        if (http.exists("/_alias/" + alias)) {
            return;
        }
        String first = alias + "-first";
        if (!http.exists("/" + first)) {
            try {
                create(first);
            } catch (ReadModelUnavailableException e) {
                if (!http.exists("/" + first)) {
                    throw e;
                }
            }
        }
        http.call("POST", "/_aliases", Map.of("actions",
                List.of(Map.of("add", Map.of("index", first, "alias", alias)))));
    }

    /** Creates an empty index that no query uses yet; returns its name. */
    String createIndex() {
        String index = alias + "-" + LocalDateTime.now().format(STAMP);
        create(index);
        return index;
    }

    private void create(String index) {
        http.call("PUT", "/" + index, json.readTree(definition));
    }

    /** Makes the queries read from {@code index} and deletes the indexes that they read before. */
    void switchTo(String index) {
        List<String> old = indexesOfTheAlias();
        List<Map<String, Object>> actions = new ArrayList<>();
        for (String previous : old) {
            actions.add(Map.of("remove", Map.of("index", previous, "alias", alias)));
        }
        actions.add(Map.of("add", Map.of("index", index, "alias", alias)));
        http.call("POST", "/_aliases", Map.of("actions", actions));
        for (String previous : old) {
            drop(previous);
        }
    }

    void drop(String index) {
        http.call("DELETE", "/" + index, null);
    }

    /** Makes what was written visible to the searches now, instead of in about a second. */
    void refresh() {
        http.call("POST", "/" + alias + "/_refresh", null);
    }

    private List<String> indexesOfTheAlias() {
        if (!http.exists("/_alias/" + alias)) {
            return List.of();
        }
        JsonNode answer = http.call("GET", "/_alias/" + alias, null);
        return new ArrayList<>(answer.propertyNames());
    }

    private static String readDefinition() {
        try (InputStream in = ReadModelIndexes.class.getResourceAsStream("/opensearch/referrals-index.json")) {
            if (in == null) {
                throw new ReadModelUnavailableException("The definition of the index is missing", null);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ReadModelUnavailableException("The definition of the index cannot be read", e);
        }
    }
}
