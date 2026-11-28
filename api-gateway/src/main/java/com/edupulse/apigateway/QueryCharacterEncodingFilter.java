package com.edupulse.apigateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Metadata filters contain characters such as "==", "||" and "[ ]". Clients like Postman send some of
 * them unencoded while encoding the rest (for example spaces as %20). For such a partly encoded URI the
 * gateway assumes nothing is encoded and encodes it again, so "%20" reaches the service as "%2520" and the
 * filter can no longer be parsed.
 * <p>
 * This filter re-encodes every query parameter in one consistent way before routing, so the URI is fully
 * encoded and is forwarded unchanged. The decoded values the service sees stay exactly the same.
 */
@Component
public class QueryCharacterEncodingFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        URI uri = exchange.getRequest().getURI();
        String rawQuery = uri.getRawQuery();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return chain.filter(exchange);
        }

        String normalized = normalizeQuery(rawQuery);
        if (normalized.equals(rawQuery)) {
            return chain.filter(exchange);
        }

        URI encodedUri = UriComponentsBuilder.fromUri(uri)
                .replaceQuery(normalized)
                .build(true)
                .toUri();
        return chain.filter(exchange.mutate()
                .request(exchange.getRequest().mutate().uri(encodedUri).build())
                .build());
    }

    /**
     * Decodes each parameter name and value, then encodes it again with the query-parameter rules.
     * A part that cannot be decoded (for example a lone "%") is left unchanged.
     */
    static String normalizeQuery(String rawQuery) {
        return Arrays.stream(rawQuery.split("&", -1))
                .map(QueryCharacterEncodingFilter::normalizeParameter)
                .collect(Collectors.joining("&"));
    }

    private static String normalizeParameter(String parameter) {
        int separator = parameter.indexOf('=');
        if (separator < 0) {
            return reencode(parameter);
        }
        return reencode(parameter.substring(0, separator)) + "=" + reencode(parameter.substring(separator + 1));
    }

    private static String reencode(String part) {
        try {
            String decoded = UriUtils.decode(part, StandardCharsets.UTF_8);
            return UriUtils.encodeQueryParam(decoded, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return part;
        }
    }

    // Runs before the gateway builds the URL of the target service
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
