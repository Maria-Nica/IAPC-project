package com.edupulse.eurekaserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.netflix.eureka.server.EurekaServerAutoConfiguration;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EurekaServerApplicationTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void eurekaServerStarts() {
        // The Eureka server configuration is only active when @EnableEurekaServer is present
        assertThat(context.getBeanNamesForType(EurekaServerAutoConfiguration.class)).isNotEmpty();
    }
}
