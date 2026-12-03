package org.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * REST application entry point; component scanning starts here and covers org.example subpackages.
 * Running main() starts Spring Boot and its embedded web server. With the default application.yml
 * settings, the backend is available at http://localhost:8080 (loopback address 127.0.0.1).
 * Postman sends requests to controller routes, for example POST http://localhost:8080/api/v1/customers.
 * The base address alone has no homepage; GET / returns 404 because no controller maps that path.
 * SERVER_ADDRESS and SERVER_PORT can override the default binding address and port.
 */
@SpringBootApplication
public class Main {
    public static void main(String[] args) {
        SpringApplication.run(Main.class, args);
    }
}
