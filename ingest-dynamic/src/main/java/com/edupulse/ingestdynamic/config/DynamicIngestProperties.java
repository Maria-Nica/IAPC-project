package com.edupulse.ingestdynamic.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "app.ingest")
public class DynamicIngestProperties {

    private int chunkSize = 800;
    private int chunkOverlap = 100;
    private int version = 1;
    private int maxSizeMb = 20;
    /** Comma-separated host allowlist, e.g. owasp.org,github.com */
    private String allowedDomains = "owasp.org,cheatsheetseries.owasp.org,cwe.mitre.org,github.com,raw.githubusercontent.com";
    private List<ConfiguredSource> sources = new ArrayList<>();

    public int getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    public int getChunkOverlap() {
        return chunkOverlap;
    }

    public void setChunkOverlap(int chunkOverlap) {
        this.chunkOverlap = chunkOverlap;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public int getMaxSizeMb() {
        return maxSizeMb;
    }

    public void setMaxSizeMb(int maxSizeMb) {
        this.maxSizeMb = maxSizeMb;
    }

    public String getAllowedDomains() {
        return allowedDomains;
    }

    public void setAllowedDomains(String allowedDomains) {
        this.allowedDomains = allowedDomains;
    }

    public List<String> allowedDomainList() {
        if (allowedDomains == null || allowedDomains.isBlank()) {
            return List.of();
        }
        return Arrays.stream(allowedDomains.split(","))
                .map(String::trim)
                .filter(domain -> !domain.isBlank())
                .toList();
    }

    public List<ConfiguredSource> getSources() {
        return sources;
    }

    public void setSources(List<ConfiguredSource> sources) {
        this.sources = sources;
    }

    /**
     * @param version optional explicit version; when null the service uses the next version after the latest
     */
    public record ConfiguredSource(SourceType type, String url, String docId, String name, Integer version) {

        // With two constructors Spring cannot tell which one binds application.yaml, so the canonical one is marked
        @ConstructorBinding
        public ConfiguredSource {
        }

        public ConfiguredSource(SourceType type, String url, String docId, String name) {
            this(type, url, docId, name, null);
        }
    }

    public enum SourceType {
        WEB_PAGE,
        REMOTE_PDF,
        REPO_DOCS
    }
}
