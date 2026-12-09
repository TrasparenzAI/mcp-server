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
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Le specifiche MCP ammettono come {@code _meta.progressToken} sia stringhe sia numeri: i tool devono
 * accettarli entrambi.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtDecoderConfig.class)
class McpProgressTokenTest {

    private static final String PAGINA_VUOTA =
            "{\"content\":[],\"page\":{\"size\":0,\"number\":0,\"totalElements\":0,\"totalPages\":0}}";

    /** Percorso e query delle richieste ricevute dai servizi simulati. */
    private static final List<URI> RICHIESTE_RICEVUTE = new CopyOnWriteArrayList<>();

    private static final HttpServer SERVIZI = avviaServizi();

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper jsonMapper;

    @BeforeEach
    void azzeraRichieste() {
        RICHIESTE_RICEVUTE.clear();
    }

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
        // tool | argomenti | progressToken | percorso atteso a valle | parametro atteso | puntatore JSON nel risultato | valore atteso
        "totale-regole                          | {\"root_rule_name\":\"AT\"} | 42                | /rule/v1/rules/AT/count      | -                 | -          | 5",
        "totale-regole                          | {\"root_rule_name\":\"AT\"} | \"token-stringa\" | /rule/v1/rules/AT/count      | -                 | -          | 5",
        "albero-regole                          | {}                         | 42                | /rule/v1/rules               | -                 | -          | {}",
        "elenco-delle-pubbliche-amministrazioni | {\"comune\":\"Pisa\"}       | 42                | /public-sites/v1/companies   | comune=Pisa       | /content   | []",
        "ultimi-risultati-controllo-trasparenza | {\"codiceIpa\":\"c_a000\"}  | 42                | /result/v1/results/codiceipa | codiceIpa=c_a000  | /contenuto | []",
    })
    void toolAccettaProgressToken(String tool, String argomenti, String progressToken, String percorsoAtteso,
            String parametroAtteso, String puntatore, String valoreAtteso) throws Exception {
        HttpResponse<String> init = mcp("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""", null);
        String sessionId = init.headers().firstValue("Mcp-Session-Id").orElseThrow();
        mcp("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", sessionId);

        HttpResponse<String> call = mcp("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{"
                + "\"name\":\"" + tool + "\",\"arguments\":" + argomenti + ","
                + "\"_meta\":{\"progressToken\":" + progressToken + "}}}", sessionId);

        assertThat(call.statusCode()).isEqualTo(200);
        JsonNode result = rispostaJsonRpc(call.body(), 2).get("result");
        assertThat(result).as("risposta JSON-RPC: %s", call.body()).isNotNull();
        assertThat(result.path("isError").asBoolean(false)).as("errore del tool: %s", result).isFalse();

        // il tool ha davvero chiamato il servizio a valle, con i parametri ricevuti
        assertThat(RICHIESTE_RICEVUTE).as("richieste ai servizi simulati").anyMatch(richiesta ->
                richiesta.getPath().equals(percorsoAtteso)
                        && ("-".equals(parametroAtteso) || parametri(richiesta).contains(parametroAtteso)));

        // e ne restituisce il risultato
        JsonNode testo = jsonMapper.readTree(result.get("content").get(0).get("text").asString());
        JsonNode valore = "-".equals(puntatore) ? testo : testo.at(puntatore);
        assertThat(valore).as("risultato del tool: %s", testo).isEqualTo(jsonMapper.readTree(valoreAtteso));
    }

    /** Parametri della query string, nella forma {@code nome=valore} decodificata. */
    private static List<String> parametri(URI richiesta) {
        String query = richiesta.getRawQuery();
        if (query == null) {
            return List.of();
        }
        return Arrays.stream(query.split("&"))
                .map(parametro -> URLDecoder.decode(parametro, StandardCharsets.UTF_8))
                .toList();
    }

    /**
     * Estrae il messaggio JSON-RPC con l'id indicato, inviato come JSON semplice o come eventi SSE
     * (le righe {@code data:} di uno stesso evento vengono ricomposte).
     */
    private JsonNode rispostaJsonRpc(String body, int id) {
        List<String> messaggi = new ArrayList<>();
        if (body.lines().anyMatch(l -> l.startsWith("data:"))) {
            StringBuilder evento = new StringBuilder();
            for (String riga : (body + "\n\n").lines().toList()) {
                if (riga.startsWith("data:")) {
                    evento.append(evento.isEmpty() ? "" : "\n").append(riga.substring("data:".length()));
                } else if (riga.isBlank() && !evento.isEmpty()) {
                    messaggi.add(evento.toString());
                    evento.setLength(0);
                }
            }
        } else {
            messaggi.add(body);
        }
        return messaggi.stream()
                .map(jsonMapper::readTree)
                .filter(messaggio -> messaggio.path("id").isIntegralNumber() && messaggio.path("id").asInt() == id)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Nessuna risposta JSON-RPC con id " + id + ": " + body));
    }

    /**
     * Invia una richiesta all'endpoint MCP. Il timeout copre l'intera risposta, corpo SSE compreso:
     * quello di {@link HttpRequest.Builder#timeout} scade solo in attesa degli header.
     */
    private HttpResponse<String> mcp(String body, String sessionId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Authorization", "Bearer " + TestJwtDecoderConfig.TOKEN_VALIDO)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (sessionId != null) {
            request.header("Mcp-Session-Id", sessionId);
        }
        CompletableFuture<HttpResponse<String>> risposta =
                http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString());
        try {
            return risposta.get(30, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            risposta.cancel(true);
            throw new AssertionError("Nessuna risposta completa dall'endpoint MCP entro 30 secondi", e);
        }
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
        RICHIESTE_RICEVUTE.add(exchange.getRequestURI());
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
