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
package it.cnr.anac.transparency.mcp_server;

import static org.assertj.core.api.Assertions.assertThat;

import it.cnr.anac.transparency.mcp_server.dto.RispostaPaginata;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifica l'endpoint MCP avviato su una porta casuale: autenticazione con token JWT e discovery
 * OAuth, protezione dal DNS rebinding sull'header Origin, CORS di health e info, schema degli
 * input dei tool e serializzazione JSON degli endpoint REST.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "mcp.security.allowed-origins=https://ammessa.example.it")
@Import(TestJwtDecoderConfig.class)
class McpEndpointIntegrationTest {

    private static final String ISSUER = "https://dica33.ba.cnr.it/keycloak/realms/trasparenzai";

    /** Origine della UI di TrasparenzAI, ammessa per CORS sugli endpoint Actuator. */
    private static final String UI_ORIGIN = "https://www.trasparenzai.it";

    private static final String INITIALIZE = """
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
            "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""";

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void richiestaSenzaTokenRifiutataConIndicazioneDeiMetadatiOAuth() throws Exception {
        HttpResponse<String> response = post(INITIALIZE, null, null, null);
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(header -> assertThat(header)
                .startsWith("Bearer")
                .contains("resource_metadata=\"http://localhost:" + port + "/.well-known/oauth-protected-resource\""));
        assertThat(response.body()).doesNotContain("serverInfo");
    }

    @Test
    void richiestaConTokenNonValidoRifiutata() throws Exception {
        HttpResponse<String> response = post(INITIALIZE, null, null, "token-falso");
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(header ->
                assertThat(header).contains("error=\"invalid_token\""));
    }

    @Test
    void endpointRestRichiedonoIlToken() throws Exception {
        assertThat(get("/conductor/workflows/default", null).statusCode()).isEqualTo(401);
        assertThat(get("/results/c_a000/last", null).statusCode()).isEqualTo(401);
        assertThat(get("/v1/results/codiceipa", null).statusCode()).isEqualTo(401);
    }

    @Test
    void healthEInfoPubblici() throws Exception {
        assertThat(get("/actuator/health", null).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/info", null).statusCode()).isEqualTo(200);
    }

    @Test
    void corsSuInfoEHealthPerLaUi() throws Exception {
        for (String path : List.of("/actuator/info", "/actuator/health")) {
            HttpResponse<String> response = get(path, null, UI_ORIGIN);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue(UI_ORIGIN);
        }
    }

    @Test
    void preflightCorsSuInfoAmmessoPerLaUi() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/info"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", UI_ORIGIN)
                .header("Access-Control-Request-Method", "GET")
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue(UI_ORIGIN);
        assertThat(response.headers().firstValue("Access-Control-Allow-Methods")).hasValueSatisfying(methods ->
                assertThat(methods).contains("GET"));
    }

    @Test
    void corsSuInfoRifiutatoPerOriginNonAmmessa() throws Exception {
        HttpResponse<String> response = get("/actuator/info", null, "https://attaccante.example.com");
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void corsDiActuatorNonApreMcpAllaUi() throws Exception {
        HttpResponse<String> response = post(INITIALIZE, UI_ORIGIN, null);
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
        assertThat(response.body()).doesNotContain("serverInfo");
    }

    @Test
    void metadatiDellaRisorsaProtettaPubblici() throws Exception {
        HttpResponse<String> response = get("/.well-known/oauth-protected-resource", null);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode metadata = jsonMapper.readTree(response.body());
        assertThat(metadata.get("resource").asString()).isEqualTo("http://localhost:" + port);
        assertThat(metadata.get("authorization_servers").get(0).asString()).isEqualTo(ISSUER);
        assertThat(metadata.get("tls_client_certificate_bound_access_tokens").asBoolean()).isFalse();
    }

    @Test
    void richiestaSenzaOriginAmmessa() throws Exception {
        assertThat(post(INITIALIZE, null, null).statusCode()).isEqualTo(200);
    }

    @Test
    void richiestaDaOriginAmmessaAccettata() throws Exception {
        assertThat(post(INITIALIZE, "https://ammessa.example.it", null).statusCode()).isEqualTo(200);
    }

    @Test
    void richiestaDaOriginNonAmmessaRifiutata() throws Exception {
        HttpResponse<String> response = post(INITIALIZE, "https://attaccante.example.com", null);
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).doesNotContain("serverInfo");
    }

    @Test
    void crawlingModeFacoltativoNelloSchemaDiFetchUrl() throws Exception {
        HttpResponse<String> init = post(INITIALIZE, null, null);
        String sessionId = init.headers().firstValue("Mcp-Session-Id").orElseThrow();
        post("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", null, sessionId);

        HttpResponse<String> list = post("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}", null, sessionId);
        JsonNode fetchUrl = null;
        for (JsonNode tool : jsonRpcResult(list.body()).get("tools")) {
            if ("fetchUrl".equals(tool.get("name").asString())) {
                fetchUrl = tool;
            }
        }
        assertThat(fetchUrl).isNotNull();
        List<String> required = new ArrayList<>();
        fetchUrl.get("inputSchema").get("required").forEach(n -> required.add(n.asString()));
        assertThat(required).containsExactly("url");
    }

    @Test
    void jsonRestMantieneOrdineDiDichiarazioneDeiCampi() {
        RispostaPaginata<String> pagina = new RispostaPaginata<>();
        pagina.setContenuto(List.of("a"));
        pagina.setNumeroDiPagina(0);
        pagina.setDimensioneDellaPagina(10);
        pagina.setElementiTotali(1L);
        pagina.setPagineTotali(1);
        pagina.setNumeroDiElementi(1);

        assertThat(jsonMapper.writeValueAsString(pagina)).isEqualTo(
                "{\"contenuto\":[\"a\"],\"numeroDiPagina\":0,\"dimensioneDellaPagina\":10,"
                        + "\"elementiTotali\":1,\"pagineTotali\":1,\"numeroDiElementi\":1}");
    }

    private HttpResponse<String> post(String body, String origin, String sessionId) throws Exception {
        return post(body, origin, sessionId, TestJwtDecoderConfig.TOKEN_VALIDO);
    }

    private HttpResponse<String> post(String body, String origin, String sessionId, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (origin != null) {
            request.header("Origin", origin);
        }
        if (sessionId != null) {
            request.header("Mcp-Session-Id", sessionId);
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return get(path, token, null);
    }

    private HttpResponse<String> get(String path, String token, String origin) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (origin != null) {
            request.header("Origin", origin);
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Estrae il campo result dalla risposta JSON-RPC, inviata come JSON semplice o come evento SSE. */
    private JsonNode jsonRpcResult(String body) {
        String json = body.lines()
                .filter(l -> l.startsWith("data:"))
                .map(l -> l.substring("data:".length()))
                .findFirst()
                .orElse(body);
        return jsonMapper.readTree(json).get("result");
    }
}
