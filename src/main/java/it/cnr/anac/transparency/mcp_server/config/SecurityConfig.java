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

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * L'endpoint MCP e gli endpoint REST richiedono un token JWT valido emesso dall'authorization
 * server configurato con {@code spring.security.oauth2.resourceserver.jwt.issuer-uri}. Restano
 * pubblici solo health e info di Actuator, la pagina di errore e i metadati OAuth della risorsa
 * protetta (RFC 9728, {@code /.well-known/oauth-protected-resource}), usati dai client MCP per
 * scoprire l'authorization server. Gli URL pubblicati nei metadati sono ricavati dalla richiesta:
 * dietro un reverse proxy servono gli header {@code X-Forwarded-*} ({@code
 * server.forward-headers-strategy}).
 *
 * <p>Il token validato popola il SecurityContext e viene inoltrato ai servizi a valle da
 * {@link FeignSecurityAuthForwardConfig}.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info", "/error").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(Customizer.withDefaults())
                .protectedResourceMetadata(metadata -> metadata.protectedResourceMetadataCustomizer(builder -> builder
                    .authorizationServer(issuerUri)
                    // Spring Security dichiara per default token legati a certificato client (mTLS, RFC 8705)
                    .tlsClientCertificateBoundAccessTokens(false))));
        return http.build();
    }
}
