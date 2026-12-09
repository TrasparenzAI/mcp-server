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

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;
import org.springframework.util.StringUtils;

/**
 * Configurazione Feign che inoltra il token Bearer della richiesta in ingresso, già validato dal
 * resource server ({@link SecurityConfig}), alle chiamate verso i servizi a valle.
 *
 * <p>Non è una {@code @Configuration} applicativa: un {@link RequestInterceptor} nel contesto
 * principale verrebbe applicato a tutti i client Feign. Va indicata esplicitamente con
 * {@code @FeignClient(configuration = FeignSecurityAuthForwardConfig.class)} solo sui client dei
 * servizi che usano il token; il crawler, che non lo richiede ed è raggiunto in HTTP, non la usa.
 */
public class FeignSecurityAuthForwardConfig {

    @Bean
    public RequestInterceptor securityContextAuthForwardingInterceptor() {
        return template -> {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            // JwtAuthenticationToken e BearerTokenAuthentication: solo token validati dal resource server,
            // che li marca come autenticati
            if (authentication instanceof AbstractOAuth2TokenAuthenticationToken<?> tokenAuthentication
                    && tokenAuthentication.isAuthenticated()
                    && StringUtils.hasText(tokenAuthentication.getToken().getTokenValue())) {
                template.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAuthentication.getToken().getTokenValue());
            }
        };
    }
}
