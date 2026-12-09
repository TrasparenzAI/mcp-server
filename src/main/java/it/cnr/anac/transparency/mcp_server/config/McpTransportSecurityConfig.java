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

import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerStreamableHttpProperties;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Trasporto MCP Streamable HTTP con validazione degli header {@code Origin} e {@code Host}.
 *
 * <p>L'autoconfigurazione di Spring AI 2.0 crea il trasporto senza validatore di sicurezza (nessun
 * controllo), quindi la protezione dal DNS rebinding dell'SDK MCP non sarebbe attiva. Questo bean la
 * sostituisce replicandone la configurazione ({@code spring.ai.mcp.server.streamable-http.*}) e
 * aggiungendo il validatore configurato con {@code mcp.security.*}.
 */
@Configuration
@EnableConfigurationProperties(McpTransportSecurityProperties.class)
public class McpTransportSecurityConfig {

    @Bean
    public WebMvcStreamableServerTransportProvider webMvcStreamableServerTransportProvider(
            @Qualifier("mcpServerJsonMapper") JsonMapper jsonMapper,
            McpServerStreamableHttpProperties streamableHttpProperties,
            McpTransportSecurityProperties securityProperties) {
        return WebMvcStreamableServerTransportProvider.builder()
                .jsonMapper(new JacksonMcpJsonMapper(jsonMapper))
                .mcpEndpoint(streamableHttpProperties.getMcpEndpoint())
                .keepAliveInterval(streamableHttpProperties.getKeepAliveInterval())
                .disallowDelete(streamableHttpProperties.isDisallowDelete())
                .securityValidator(DefaultServerTransportSecurityValidator.builder()
                        .allowedOrigins(securityProperties.allowedOrigins())
                        .allowedHosts(securityProperties.allowedHosts())
                        .build())
                .build();
    }
}
