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

import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import it.cnr.anac.transparency.mcp_server.clients.PublicSiteClient;
import it.cnr.anac.transparency.mcp_server.dto.CompanyDto;

import it.cnr.anac.transparency.mcp_server.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.annotation.McpProgressToken;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.Map;

@Slf4j
@RequiredArgsConstructor
@Service
public class PublicSiteTool {

    @Value("${public-sites.company-search-max-results:100}")
    Integer companySearchMaxResults;

    private final PublicSiteClient publicSiteClient;

    @McpTool(name = "elenco-delle-pubbliche-amministrazioni",
            description = "Ricerca una pubblica amministrazione (PA) attraverso alcune informazioni " +
            "disponibili nell'Indice delle PA (IPA). E' possibile fornire opzionalmente alcuni " +
            "parametri per filtrare le pubbliche amministrazioni fornite." +
            "I Risultati sono paginati, puoi usare il parametro page per ottenere le pagine diverse" +
            "dalla prima e scorrere così tutti i risultati." +
            "Nella risposta puoi trovare il numero di risultati totali e il numero di pagine totali.")
    public PageResponse<CompanyDto> listCompanies(
            McpSyncServerExchange exchange,
            @McpToolParam(description = "codice categoria IPA dell'ente", required = false) String codiceCategoria,
            @McpToolParam(description = "codice fiscale", required = false) String codiceFiscaleEnte,
            @McpToolParam(description = "codice ipa", required = false) String codiceIpa,
            @McpToolParam(description = "denominazione ente - descrizione ente", required = false) String denominazioneEnte,
            @McpToolParam(description = "comune", required = false) String comune,
            @McpToolParam(description = "provincia", required = false) String provincia,
            @McpToolParam(description = "id ipa from", required = false) Long idIpaFrom,
            @McpToolParam(description = "senza indirizzo", required = false) Boolean withoutAddress,
            @McpToolParam(description = "regione", required = false) String regione,
            @McpToolParam(description = "page - la pagina di risultati da ottenere", required = false) Integer page,
            @McpProgressToken String progressToken) {

        exchange.loggingNotification(McpSchema.LoggingMessageNotification.builder() // (3)
                .level(McpSchema.LoggingLevel.DEBUG)
                .data(
                        String.format("Call listCompanies with param with codiceCategoria: %s, codiceFiscaleEnte: %s" +
                                        "codiceIpa: %s, denominazione: %s, comune: %s provincia: %s, regione: %s",
                                        codiceCategoria, codiceFiscaleEnte, codiceIpa, denominazioneEnte,
                                        comune, provincia, regione))
                .meta(Map.of())
                .build());

        log.info("Call listCompanies with param with codiceCategoria: {}, codiceFiscaleEnte: {}" +
                "codiceIpa: {}, denominazione: {}, comune: {} provincia: {}, regione: {}. Search Max Results: {}",
                codiceCategoria, codiceFiscaleEnte, codiceIpa, denominazioneEnte,
                comune, provincia, regione, companySearchMaxResults);

        PageResponse<CompanyDto> results = publicSiteClient.listCompanies(
                codiceCategoria, codiceFiscaleEnte, codiceIpa, denominazioneEnte,
                comune, provincia, idIpaFrom, withoutAddress, regione, page, companySearchMaxResults, null
        );
        log.info("Trovate {} pubbliche amministrazioni", results.page().totalElements());
        return results;
    }
}
