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
package it.cnr.anac.transparency.mcp_server.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifica che i timestamp in millisecondi restituiti da Conductor siano convertiti in
 * {@link LocalDateTime} UTC dal deserializzatore Jackson 3.
 */
class WorkflowDtoTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void deserializzaTimestampInMillisecondiComeLocalDateTimeUtc() {
        String json = """
                {
                  "createTime": 1761148800318,
                  "updateTime": 1761213641329,
                  "endTime": 0,
                  "status": "COMPLETED",
                  "codiceIpa": "c_a000",
                  "rootRule": "AT",
                  "workflowId": "328b5403-5fb3-4351-8b6e-692abcb5b3c8",
                  "campoSconosciuto": "ignorato"
                }
                """;

        WorkflowDto dto = mapper.readValue(json, WorkflowDto.class);

        assertThat(dto.createTime()).isEqualTo(LocalDateTime.of(2025, 10, 22, 16, 0, 0, 318_000_000));
        assertThat(dto.updateTime()).isEqualTo(LocalDateTime.of(2025, 10, 23, 10, 0, 41, 329_000_000));
        assertThat(dto.endTime()).isNull();
        assertThat(dto.status()).isEqualTo("COMPLETED");
        assertThat(dto.workflowId()).isEqualTo("328b5403-5fb3-4351-8b6e-692abcb5b3c8");
    }
}
