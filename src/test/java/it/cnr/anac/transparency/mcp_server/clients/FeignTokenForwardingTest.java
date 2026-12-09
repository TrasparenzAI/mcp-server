/*
 * Copyright (C) 2025 Consiglio Nazionale delle Ricerche
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Affero General Public License as
 *     published by the Free Software Foundation, either version 3 of the
 *     License, or (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Affero General Public License for more details.
 *
 *     You should have received a copy of the GNU Affero General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package it.cnr.anac.transparency.mcp_server.clients;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import it.cnr.anac.transparency.mcp_server.dto.CrawlerRequest;
import it.cnr.anac.transparency.mcp_server.dto.CrawlingMode;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Il token Bearer della richiesta in ingresso va inoltrato ai servizi a valle che lo usano, ma non
 * al crawler, che non lo richiede ed è raggiunto in HTTP.
 */
@SpringBootTest
class FeignTokenForwardingTest {

    private static final String TOKEN = "token-utente";

    private static final Map<String, Optional<String>> AUTHORIZATION_RICEVUTA = new ConcurrentHashMap<>();

    private static final HttpServer SERVER = avviaServer();

    @Autowired
    private CrawlerClient crawlerClient;

    @Autowired
    private ConductorClient conductorClient;

    @DynamicPropertySource
    static void urlServizi(DynamicPropertyRegistry registry) {
        String baseUrl = "http://localhost:" + SERVER.getAddress().getPort();
        registry.add("crawler.base-url", () -> baseUrl + "/crawler");
        registry.add("conductor.base-url", () -> baseUrl + "/conductor");
    }

    @BeforeEach
    void autenticaUtente() {
        Jwt jwt = Jwt.withTokenValue(TOKEN)
                .header("alg", "none")
                .subject("utente-test")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        AUTHORIZATION_RICEVUTA.clear();
    }

    @AfterEach
    void pulisciContesto() {
        SecurityContextHolder.clearContext();
    }

    @AfterAll
    static void fermaServer() {
        SERVER.stop(0);
    }

    @Test
    void tokenInoltratoAConductor() {
        conductorClient.getWorkflow("c_a000");
        assertThat(AUTHORIZATION_RICEVUTA.get("/conductor")).contains("Bearer " + TOKEN);
    }

    @Test
    void tokenNonInoltratoAlCrawler() {
        crawlerClient.fetchURL(CrawlerRequest.of(CrawlingMode.httpStream, "https://www.example.it"));
        assertThat(AUTHORIZATION_RICEVUTA.get("/crawler")).isEmpty();
    }

    private static HttpServer avviaServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/crawler", exchange -> rispondi(exchange, "/crawler", "{\"content\":\"ok\"}"));
            server.createContext("/conductor", exchange -> rispondi(exchange, "/conductor", "[]"));
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void rispondi(com.sun.net.httpserver.HttpExchange exchange, String servizio, String json)
            throws IOException {
        AUTHORIZATION_RICEVUTA.put(servizio,
                Optional.ofNullable(exchange.getRequestHeaders().getFirst("Authorization")));
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
