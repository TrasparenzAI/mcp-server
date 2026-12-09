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
package it.cnr.anac.transparency.mcp_server.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import it.cnr.anac.transparency.mcp_server.clients.ConductorClient;
import it.cnr.anac.transparency.mcp_server.dto.WorkflowDto;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Scelta dell'ultimo workflow COMPLETED, anche con workflow in corso (endTime assente o 0), falliti o interrotti. */
class ConductorServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ConductorClient client = mock(ConductorClient.class);
    private final ConductorService service = new ConductorService(client);

    /** Workflow come li restituisce Conductor (timestamp in millisecondi, 0 se non concluso). */
    private static List<WorkflowDto> workflows(String json) {
        return JSON.readValue(json, new TypeReference<List<WorkflowDto>>() { });
    }

    @Test
    void workflowNonConclusoNonFaFallireLaSceltaETornaQuelloCompletato() {
        when(client.getWorkflow("c_a000")).thenReturn(workflows("""
                [{"workflowId":"completato","status":"COMPLETED","createTime":1761148800318,"endTime":1761252944000},
                 {"workflowId":"in-corso","status":"RUNNING","createTime":1761300000000,"endTime":0}]"""));

        assertThat(service.getLastWorkflow("c_a000")).map(WorkflowDto::workflowId).contains("completato");
    }

    @Test
    void traICompletatiVinceLaDataDiFinePiuRecente() {
        when(client.getWorkflow("c_a000")).thenReturn(workflows("""
                [{"workflowId":"vecchio","status":"COMPLETED","createTime":1761000000000,"endTime":1761100000000},
                 {"workflowId":"in-corso","status":"RUNNING","createTime":1761300000000},
                 {"workflowId":"recente","status":"COMPLETED","createTime":1761148800318,"endTime":1761252944000}]"""));

        assertThat(service.getLastWorkflow("c_a000")).map(WorkflowDto::workflowId).contains("recente");
    }

    @Test
    void workflowFallitiOInterrottiNonContanoAncheSeFinitiDopo() {
        when(client.getWorkflow("c_a000")).thenReturn(workflows("""
                [{"workflowId":"completato","status":"COMPLETED","createTime":1761000000000,"endTime":1761100000000},
                 {"workflowId":"interrotto","status":"TERMINATED","createTime":1761200000000,"endTime":1761300000000},
                 {"workflowId":"fallito","status":"FAILED","createTime":1761250000000,"endTime":1761350000000},
                 {"workflowId":"rilanciato","status":"RUNNING","createTime":1761260000000,"endTime":1761360000000}]"""));

        assertThat(service.getLastWorkflow("c_a000")).map(WorkflowDto::workflowId).contains("completato");
    }

    @Test
    void senzaCompletatiDellEnteUsaQuelliDelCrawler() {
        when(client.getWorkflow("c_a000")).thenReturn(workflows("""
                [{"workflowId":"fallito","status":"FAILED","createTime":1761300000000,"endTime":1761350000000},
                 null]"""));
        when(client.getWorkflowCrawlerAmministrazioneTrasparente()).thenReturn(workflows("""
                [{"workflowId":"in-corso","status":"RUNNING","createTime":1761300000000,"endTime":0},
                 {"workflowId":"crawler","status":"COMPLETED","createTime":1761148800318,"endTime":1761252944000}]"""));

        assertThat(service.getLastWorkflow("c_a000")).map(WorkflowDto::workflowId).contains("crawler");
    }

    @Test
    void senzaCompletatiRestituisceVuoto() {
        when(client.getWorkflow("c_a000")).thenReturn(null);
        when(client.getWorkflowCrawlerAmministrazioneTrasparente()).thenReturn(workflows("""
                [{"workflowId":"in-corso","status":"RUNNING","createTime":1761300000000,"endTime":0}]"""));

        assertThat(service.getLastWorkflow("c_a000")).isEqualTo(Optional.empty());
    }

    @Test
    void nessunWorkflowRestituisceVuoto() {
        when(client.getWorkflow("c_a000")).thenReturn(null);
        when(client.getWorkflowCrawlerAmministrazioneTrasparente()).thenReturn(null);

        assertThat(service.getLastWorkflow("c_a000")).isEqualTo(Optional.empty());
    }
}
