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

import it.cnr.anac.transparency.mcp_server.clients.ConductorClient;
import it.cnr.anac.transparency.mcp_server.dto.WorkflowDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@RequiredArgsConstructor
@Service
public class ConductorService {

    private final ConductorClient conductorClient;

    /** Stato di Conductor dei workflow terminati con successo. */
    static final String COMPLETED = "COMPLETED";

    /** Ordine tra workflow conclusi: per data di fine, a parità per data di creazione. */
    static final Comparator<WorkflowDto> ORDINE_WORKFLOW = Comparator
            .comparing(WorkflowDto::endTime, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(WorkflowDto::createTime, Comparator.nullsFirst(Comparator.naturalOrder()));

    /**
     * Ultimo workflow COMPLETED dell'ente (quello con la data di fine più recente) o, se l'ente non
     * ne ha, l'ultimo workflow COMPLETED complessivo del crawler. Come negli altri servizi di
     * TrasparenzAI, i workflow in corso, falliti o interrotti non contano.
     */
    public Optional<WorkflowDto> getLastWorkflow(String codiceIpa) {
        return ultimoCompletato(conductorClient.getWorkflow(codiceIpa))
                .or(() -> ultimoCompletato(conductorClient.getWorkflowCrawlerAmministrazioneTrasparente()));
    }

    private static Optional<WorkflowDto> ultimoCompletato(List<WorkflowDto> workflows) {
        if (workflows == null) {
            return Optional.empty();
        }
        return workflows.stream()
                .filter(Objects::nonNull)
                .filter(workflow -> COMPLETED.equals(workflow.status()))
                .max(ORDINE_WORKFLOW);
    }
}