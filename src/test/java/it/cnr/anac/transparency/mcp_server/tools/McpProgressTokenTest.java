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
package it.cnr.anac.transparency.mcp_server.tools;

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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Le specifiche MCP ammettono come {@code _meta.progressToken} sia stringhe sia numeri: i tool devono
 * accettarli entrambi.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtDecoderConfig.class)
class McpProgressTokenTest {

    private static final String PAGINA_VUOTA =
            "{\"content\":[],\"page\":{\"size\":0,\"number\":0,\"totalElements\":0,\"totalPages\":0}}";

    private static final HttpServer SERVIZI = avviaServizi();

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void urlServizi(DynamicPropertyRegistry registry) {
        String baseUrl = "http://localhost:" + SERVIZI.getAddress().getPort();
        registry.add("rule.base-url", () -> baseUrl + "/rule");
        registry.add("public-sites.base-url", () -> baseUrl + "/public-sites");
        registry.add("result-service.base-url", () -> baseUrl + "/result");
    }

    @AfterAll
    static void fermaServizi() {
        SERVIZI.stop(0);
    }

    @ParameterizedTest(name = "{0} con progressToken {2}")
    @CsvSource(delimiter = '|', value = {
        "totale-regole                          | {\"root_rule_name\":\"AT\"} | 42",
        "totale-regole                          | {\"root_rule_name\":\"AT\"} | \"token-stringa\"",
        "albero-regole                          | {}                         | 42",
        "elenco-delle-pubbliche-amministrazioni | {\"comune\":\"Pisa\"}       | 42",
        "ultimi-risultati-controllo-trasparenza | {\"codiceIpa\":\"c_a000\"}  | 42",
    })
    void toolAccettaProgressToken(String tool, String argomenti, String progressToken) throws Exception {
        HttpResponse<String> init = mcp("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""", null);
        String sessionId = init.headers().firstValue("Mcp-Session-Id").orElseThrow();
        mcp("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", sessionId);

        HttpResponse<String> call = mcp("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{"
                + "\"name\":\"" + tool + "\",\"arguments\":" + argomenti + ","
                + "\"_meta\":{\"progressToken\":" + progressToken + "}}}", sessionId);

        assertThat(call.statusCode()).isEqualTo(200);
        assertThat(call.body()).contains("\"isError\":false").doesNotContain("argument type mismatch");
    }

    private HttpResponse<String> mcp(String body, String sessionId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Authorization", "Bearer " + TestJwtDecoderConfig.TOKEN_VALIDO)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (sessionId != null) {
            request.header("Mcp-Session-Id", sessionId);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer avviaServizi() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/rule/v1/rules", exchange -> rispondi(exchange,
                    exchange.getRequestURI().getPath().endsWith("/count") ? "5" : "{}"));
            server.createContext("/public-sites/v1/companies", exchange -> rispondi(exchange, PAGINA_VUOTA));
            server.createContext("/result/v1/results/codiceipa", exchange -> rispondi(exchange, PAGINA_VUOTA));
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void rispondi(HttpExchange exchange, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
