package com.edupulse.ingestdynamic.controller;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties.ConfiguredSource;

import java.util.List;

/**
 * Optional request body. When {@code sources} is null or empty, the configured demo sources are used.
 */
public record IngestRequest(List<ConfiguredSource> sources) {
}
