package com.edupulse.apigateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "eureka.client.enabled=false")
class ApiGatewayApplicationTest {

    @Autowired
    private Environment environment;

    @Autowired
    private RouteDefinitionLocator routeDefinitionLocator;

    @Test
    void gatewayStartsWithEurekaBasedRouting() {
        assertThat(routeDefinitionLocator).isNotNull();
        assertThat(environment.getProperty("spring.cloud.gateway.server.webflux.discovery.locator.enabled"))
                .isEqualTo("true");
        assertThat(environment.getProperty("server.port")).isEqualTo("8080");
    }
}
