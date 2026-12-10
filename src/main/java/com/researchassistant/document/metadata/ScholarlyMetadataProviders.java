package com.researchassistant.document.metadata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.reference.service.ReferenceNormalizationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

abstract class AbstractScholarlyMetadataProvider implements BibliographicMetadataProvider {
    private static final Duration TIMEOUT = Duration.ofSeconds(4);

    protected final ObjectMapper objectMapper = new ObjectMapper();
    protected final ReferenceNormalizationService normalizationService;
    private final HttpClient httpClient;
    private final boolean enabled;

    protected AbstractScholarlyMetadataProvider(
            ReferenceNormalizationService normalizationService,
            @Value("${research-assistant.metadata.external.enabled:false}") boolean enabled
    ) {
        this.normalizationService = normalizationService;
        this.enabled = enabled;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public boolean available() {
        return enabled;
    }

    protected Optional<JsonNode> getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(TIMEOUT)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Skilite-Scholar/1.0 (metadata resolution)")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300 || response.body() == null || response.body().isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readTree(response.body()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    protected String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    protected String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() || value.asText().isBlank() ? null : value.asText().trim();
    }

    protected String firstArrayText(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isArray() || value.isEmpty()) {
            return null;
        }
        String text = value.get(0).asText(null);
        return text == null || text.isBlank() ? null : text.trim();
    }

    protected Integer yearFromDateParts(JsonNode dateParts) {
        if (dateParts == null || !dateParts.isArray() || dateParts.isEmpty()) {
            return null;
        }
        JsonNode first = dateParts.get(0);
        if (!first.isArray() || first.isEmpty() || !first.get(0).canConvertToInt()) {
            return null;
        }
        int year = first.get(0).asInt();
        return year >= 1000 ? year : null;
    }

    protected String joinAuthors(List<String> authors) {
        return authors == null || authors.isEmpty() ? null : String.join("; ", authors);
    }

    protected BibliographicMetadata mergeSeed(BibliographicMetadata seed, BibliographicMetadata resolved) {
        return seed == null ? resolved : seed.merge(resolved);
    }
}

@Component
class CrossrefMetadataProvider extends AbstractScholarlyMetadataProvider {
    CrossrefMetadataProvider(ReferenceNormalizationService normalizationService,
            @Value("${research-assistant.metadata.external.enabled:false}") boolean enabled) {
        super(normalizationService, enabled);
    }

    @Override
    public String name() {
        return "Crossref";
    }

    @Override
    public Optional<BibliographicMetadata> resolve(BibliographicMetadata seed) {
        String doi = normalizationService.normalizeDoi(seed == null ? null : seed.doi());
        String url = doi != null
                ? "https://api.crossref.org/works/" + encoded(doi)
                : seed != null && seed.title() != null && !seed.title().isBlank()
                ? "https://api.crossref.org/works?rows=1&query.title=" + encoded(seed.title())
                : null;
        if (url == null) return Optional.empty();
        return getJson(url).map(root -> doi != null ? root.path("message") : root.path("message").path("items").path(0))
                .filter(JsonNode::isObject)
                .map(this::toMetadata);
    }
    @Override public List<BibliographicMetadata> candidates(BibliographicMetadata seed) {
        if(normalizationService.normalizeDoi(seed.doi())!=null)return resolve(seed).stream().toList();
        if(seed.title()==null||seed.title().isBlank())return List.of();
        return getJson("https://api.crossref.org/works?rows=5&query.title="+encoded(seed.title())).map(root->{var out=new ArrayList<BibliographicMetadata>();root.path("message").path("items").forEach(node->{if(node.isObject())out.add(toMetadata(node));});return List.copyOf(out);}).orElse(List.of());
    }

    private BibliographicMetadata toMetadata(JsonNode message) {
        List<String> authors = new ArrayList<>();
        for (JsonNode author : message.path("author")) {
            String family = text(author, "family");
            String given = text(author, "given");
            String name = family != null && given != null ? family + ", " + given : family != null ? family : given;
            if (name != null) authors.add(name);
        }
        String doi = normalizationService.normalizeDoi(text(message, "DOI"));
        return new BibliographicMetadata(
                firstArrayText(message, "title"),
                joinAuthors(authors),
                yearFromDateParts(message.path("issued").path("date-parts")),
                firstArrayText(message, "container-title"),
                null,
                text(message, "publisher"),
                text(message, "volume"),
                text(message, "issue"),
                text(message, "page")!=null?text(message, "page"):text(message,"article-number"),
                doi,
                firstArrayText(message, "ISBN"),
                firstArrayText(message, "ISSN"),
                text(message, "URL"),
                sourceType(text(message, "type")),
                null,
                "CROSSREF",
                doi == null ? 0.82d : 0.97d
        );
    }

    private String sourceType(String type) {
        if (type == null) return null;
        return switch (type) {
            case "journal-article" -> "JOURNAL_ARTICLE";
            case "book" -> "BOOK";
            case "book-chapter" -> "BOOK_CHAPTER";
            case "proceedings-article" -> "CONFERENCE_PAPER";
            case "report" -> "REPORT";
            default -> null;
        };
    }
}

@Component
class DataCiteMetadataProvider extends AbstractScholarlyMetadataProvider {
    DataCiteMetadataProvider(ReferenceNormalizationService normalizationService,
            @Value("${research-assistant.metadata.external.enabled:false}") boolean enabled) {
        super(normalizationService, enabled);
    }

    @Override
    public String name() {
        return "DataCite";
    }

    @Override
    public Optional<BibliographicMetadata> resolve(BibliographicMetadata seed) {
        String doi = normalizationService.normalizeDoi(seed == null ? null : seed.doi());
        if (doi == null) return Optional.empty();
        return getJson("https://api.datacite.org/dois/" + encoded(doi))
                .map(root -> root.path("data").path("attributes"))
                .filter(JsonNode::isObject)
                .map(attributes -> toMetadata(attributes, doi));
    }

    private BibliographicMetadata toMetadata(JsonNode attributes, String doi) {
        List<String> authors = new ArrayList<>();
        for (JsonNode creator : attributes.path("creators")) {
            String family = text(creator, "familyName");
            String given = text(creator, "givenName");
            String name = family != null && given != null ? family + ", " + given : text(creator, "name");
            if (name != null) authors.add(name);
        }
        return new BibliographicMetadata(
                firstArrayText(attributes, "titles"),
                joinAuthors(authors),
                attributes.path("publicationYear").canConvertToInt() ? attributes.path("publicationYear").asInt() : null,
                null,
                null,
                text(attributes, "publisher"),
                null,
                null,
                null,
                doi,
                null,
                null,
                text(attributes, "url"),
                dataCiteType(attributes.path("types")),
                null,
                "DATACITE",
                0.95d
        );
    }

    private String dataCiteType(JsonNode types) {
        String resourceType = text(types, "resourceTypeGeneral");
        if (resourceType == null) return null;
        return switch (resourceType.toLowerCase(java.util.Locale.ROOT)) {
            case "dataset" -> "DATASET";
            case "text" -> "REPORT";
            case "book" -> "BOOK";
            default -> null;
        };
    }

    @Override
    protected String firstArrayText(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isArray() || value.isEmpty()) return null;
        JsonNode first = value.get(0);
        String text = first.isObject() ? text(first, "title") : first.asText(null);
        return text == null || text.isBlank() ? null : text.trim();
    }
}

@Component
class OpenAlexMetadataProvider extends AbstractScholarlyMetadataProvider {
    OpenAlexMetadataProvider(ReferenceNormalizationService normalizationService,
            @Value("${research-assistant.metadata.external.enabled:false}") boolean enabled) {
        super(normalizationService, enabled);
    }

    @Override
    public String name() {
        return "OpenAlex";
    }

    @Override
    public Optional<BibliographicMetadata> resolve(BibliographicMetadata seed) {
        String doi = normalizationService.normalizeDoi(seed == null ? null : seed.doi());
        String url = doi != null
                ? "https://api.openalex.org/works/https://doi.org/" + encoded(doi)
                : seed != null && seed.title() != null && !seed.title().isBlank()
                ? "https://api.openalex.org/works?per-page=1&search=" + encoded(seed.title())
                : null;
        if (url == null) return Optional.empty();
        return getJson(url).map(root -> doi != null ? root : root.path("results").path(0))
                .filter(JsonNode::isObject)
                .map(this::toMetadata);
    }
    @Override public List<BibliographicMetadata> candidates(BibliographicMetadata seed) {
        if(normalizationService.normalizeDoi(seed.doi())!=null)return resolve(seed).stream().toList();
        if(seed.title()==null||seed.title().isBlank())return List.of();
        return getJson("https://api.openalex.org/works?per-page=5&search="+encoded(seed.title())).map(root->{var out=new ArrayList<BibliographicMetadata>();root.path("results").forEach(node->{if(node.isObject())out.add(toMetadata(node));});return List.copyOf(out);}).orElse(List.of());
    }

    private BibliographicMetadata toMetadata(JsonNode work) {
        List<String> authors = new ArrayList<>();
        for (JsonNode authorship : work.path("authorships")) {
            String name = text(authorship.path("author"), "display_name");
            if (name != null) authors.add(name);
        }
        String doi = normalizationService.normalizeDoi(text(work, "doi"));
        JsonNode source = work.path("primary_location").path("source");
        return new BibliographicMetadata(
                text(work, "title"),
                joinAuthors(authors),
                work.path("publication_year").canConvertToInt() ? work.path("publication_year").asInt() : null,
                text(source, "display_name"),
                null,
                null,
                null,
                null,
                null,
                doi,
                null,
                null,
                text(work, "landing_page_url"),
                sourceType(text(work, "type")),
                null,
                "OPENALEX",
                doi == null ? 0.78d : 0.94d
        );
    }

    private String sourceType(String type) {
        if (type == null) return null;
        return switch (type) {
            case "article" -> "JOURNAL_ARTICLE";
            case "book" -> "BOOK";
            case "book-chapter" -> "BOOK_CHAPTER";
            case "report" -> "REPORT";
            case "dissertation" -> "THESIS";
            default -> null;
        };
    }
}
