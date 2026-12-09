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
package it.cnr.anac.transparency.mcp_server.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Controlli sugli header HTTP delle richieste all'endpoint MCP, contro attacchi di DNS rebinding
 * (CVE-2026-35568).
 *
 * @param allowedOrigins origini browser ammesse (es. {@code https://app.example.it}, anche con
 *     porta jolly {@code http://localhost:*}). Le richieste senza header {@code Origin}, inviate
 *     dai client MCP non browser, sono sempre ammesse; con la lista vuota ogni richiesta con header
 *     {@code Origin} viene rifiutata.
 * @param allowedHosts valori ammessi per l'header {@code Host} (es. {@code mcp.example.it}). Con la
 *     lista vuota l'header {@code Host} non viene controllato.
 */
@ConfigurationProperties(prefix = "mcp.security")
public record McpTransportSecurityProperties(List<String> allowedOrigins, List<String> allowedHosts) {

    public McpTransportSecurityProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        allowedHosts = allowedHosts == null ? List.of() : List.copyOf(allowedHosts);
    }
}
