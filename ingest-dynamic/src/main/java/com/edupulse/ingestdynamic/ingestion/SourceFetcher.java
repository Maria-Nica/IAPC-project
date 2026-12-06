package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.ConfiguredSource;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Downloads remote sources after checking the domain allowlist and size limit.
 */
@Component
public class SourceFetcher {

    private static final Logger log = LoggerFactory.getLogger(SourceFetcher.class);

    private final HttpClient httpClient;
    private final DynamicIngestProperties properties;
    private final Set<String> allowedDomains;

    public SourceFetcher(HttpClient httpClient, DynamicIngestProperties properties) {
        this.httpClient = httpClient;
        this.properties = properties;
        this.allowedDomains = properties.allowedDomainList().stream()
                .map(domain -> domain.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public FetchedSource fetch(ConfiguredSource source) {
        if (source == null || source.url() == null || source.url().isBlank()) {
            throw new IngestException("A source URL is required");
        }
        if (source.type() == null) {
            throw new IngestException("A source type is required");
        }

        URI uri = parseUri(source.url());
        assertAllowed(uri);

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", "edupulse-ingest-dynamic")
                .GET()
                .build();

        HttpResponse<byte[]> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new IngestException("Could not download " + source.url());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IngestException("Download interrupted for " + source.url());
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IngestException("Download failed for " + source.url() + " with HTTP " + response.statusCode());
        }

        byte[] body = response.body() == null ? new byte[0] : response.body();
        long maxBytes = properties.getMaxSizeMb() * 1024L * 1024L;
        if (body.length == 0) {
            throw new IngestException("Downloaded content is empty: " + source.url());
        }
        if (body.length > maxBytes) {
            throw new IngestException("Downloaded content exceeds " + properties.getMaxSizeMb() + " MB: " + source.url());
        }

        String contentType = response.headers().firstValue("content-type").orElse("");
        String name = (source.name() == null || source.name().isBlank())
                ? defaultName(source.type(), uri)
                : source.name();

        log.info("Fetched remote source type={} url={} bytes={} contentType={}",
                source.type(), source.url(), body.length, contentType);
        return new FetchedSource(source.type(), source.url(), source.docId(), name, body, contentType);
    }

    private void assertAllowed(URI uri) {
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IngestException("URL host is missing");
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        boolean allowed = allowedDomains.stream().anyMatch(domain ->
                normalized.equals(domain) || normalized.endsWith("." + domain));
        if (!allowed) {
            throw new IngestException("Domain is not allowlisted: " + host);
        }
    }

    private static URI parseUri(String url) {
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) {
                throw new IngestException("Only http(s) URLs are supported");
            }
            return uri;
        } catch (IllegalArgumentException e) {
            throw new IngestException("Malformed URL: " + url);
        }
    }

    private static String defaultName(SourceType type, URI uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        int slash = path.lastIndexOf('/');
        String last = slash >= 0 ? path.substring(slash + 1) : path;
        if (last.isBlank()) {
            return type.name().toLowerCase(Locale.ROOT) + " " + uri.getHost();
        }
        return last;
    }
}
