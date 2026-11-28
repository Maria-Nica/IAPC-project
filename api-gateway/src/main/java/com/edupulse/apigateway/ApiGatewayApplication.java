package com.edupulse.apigateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The only public entry point (port 8080). Routes are created from the services registered in Eureka,
 * for example /retrieval-pre/api/compliance/ask is forwarded to retrieval-pre as /api/compliance/ask.
 */
@SpringBootApplication
public class ApiGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiGatewayApplication.class, args);
    }
}
