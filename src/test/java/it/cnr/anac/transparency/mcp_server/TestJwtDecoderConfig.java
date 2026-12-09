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

import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Sostituisce il decoder JWT basato su Keycloak: accetta solo {@link #TOKEN_VALIDO}, così i test non
 * dipendono dall'authorization server.
 */
@TestConfiguration
public class TestJwtDecoderConfig {

    public static final String TOKEN_VALIDO = "token-valido";

    @Bean
    JwtDecoder jwtDecoder() {
        return token -> {
            if (!TOKEN_VALIDO.equals(token)) {
                throw new BadJwtException("Token non valido");
            }
            return Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject("utente-test")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build();
        };
    }
}
