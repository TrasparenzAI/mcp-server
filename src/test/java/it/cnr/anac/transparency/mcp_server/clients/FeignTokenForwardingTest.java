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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import it.cnr.anac.transparency.mcp_server.TestJwtDecoderConfig;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Il token Bearer validato della richiesta in ingresso va inoltrato ai servizi a valle che lo usano,
 * ma non al crawler, che non lo richiede ed è raggiunto in HTTP. Le richieste passano dal filtro JWT
 * reale (con il decoder di prova) e dal trasporto MCP, sullo stesso percorso usato in esercizio.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtDecoderConfig.class)
class FeignTokenForwardingTest {

    private static final String BEARER = "Bearer " + TestJwtDecoderConfig.TOKEN_VALIDO;

    /** Header Authorization ricevuto per ogni servizio simulato, se la richiesta è arrivata. */
    private static final Map<String, Optional<String>> AUTHORIZATION_RICEVUTA = new ConcurrentHashMap<>();

    private static final HttpServer SERVIZI = avviaServizi();

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private ConductorClient conductorClient;

    @DynamicPropertySource
    static void urlServizi(DynamicPropertyRegistry registry) {
        String baseUrl = "http://localhost:" + SERVIZI.getAddress().getPort();
        registry.add("crawler.base-url", () -> baseUrl + "/crawler");
        registry.add("conductor.base-url", () -> baseUrl + "/conductor");
    }

    @BeforeEach
    void azzeraRichieste() {
        AUTHORIZATION_RICEVUTA.clear();
    }

    @AfterEach
    void pulisciContesto() {
        SecurityContextHolder.clearContext();
    }

    @AfterAll
    static void fermaServizi() {
        SERVIZI.stop(0);
    }

    @Test
    void tokenValidatoInoltratoAConductorDaEndpointRest() throws Exception {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/conductor/workflows/default"))
                        .header("Authorization", BEARER)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(AUTHORIZATION_RICEVUTA.get("/conductor")).contains(BEARER);
    }

    @Test
    void tokenNonInoltratoAlCrawlerDalToolMcp() throws Exception {
        HttpResponse<String> init = mcp("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""", null);
        String sessionId = init.headers().firstValue("Mcp-Session-Id").orElseThrow();
        mcp("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", sessionId);

        HttpResponse<String> call = mcp("""
                {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"fetchUrl",
                "arguments":{"url":"https://www.example.it","crawlingMode":"httpStream"}}}""", sessionId);

        assertThat(call.statusCode()).isEqualTo(200);
        assertThat(call.body()).contains("\"isError\":false");
        assertThat(AUTHORIZATION_RICEVUTA).containsKey("/crawler");
        assertThat(AUTHORIZATION_RICEVUTA.get("/crawler")).isEmpty();
    }

    @Test
    void autenticazioneNonValidataNonInoltrata() {
        Jwt jwt = Jwt.withTokenValue("token-non-validato")
                .header("alg", "none")
                .subject("utente-test")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        // Il costruttore senza authorities crea un'autenticazione non marcata come autenticata
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        conductorClient.getWorkflow("c_a000");

        assertThat(AUTHORIZATION_RICEVUTA).containsKey("/conductor");
        assertThat(AUTHORIZATION_RICEVUTA.get("/conductor")).isEmpty();
    }

    private HttpResponse<String> mcp(String body, String sessionId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Authorization", BEARER)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (sessionId != null) {
            request.header("Mcp-Session-Id", sessionId);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer avviaServizi() {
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

    private static void rispondi(HttpExchange exchange, String servizio, String json) throws IOException {
        AUTHORIZATION_RICEVUTA.put(servizio,
                Optional.ofNullable(exchange.getRequestHeaders().getFirst("Authorization")));
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
