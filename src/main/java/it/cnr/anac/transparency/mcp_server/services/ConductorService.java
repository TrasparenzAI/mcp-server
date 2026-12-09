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
import lombok.val;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@RequiredArgsConstructor
@Service
public class ConductorService {

    private final ConductorClient conductorClient;

    /**
     * Ordine per scegliere l'ultimo workflow: per data di fine, con i workflow non conclusi
     * (data di fine assente) prima di quelli conclusi; a parità, per data di creazione.
     */
    static final Comparator<WorkflowDto> ORDINE_WORKFLOW = Comparator
            .comparing(WorkflowDto::endTime, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(WorkflowDto::createTime, Comparator.nullsFirst(Comparator.naturalOrder()));

    /**
     * Ultimo workflow concluso dell'ente (quello con la data di fine più recente), o in mancanza
     * l'ultimo workflow complessivo del crawler. Se nessun workflow è concluso restituisce il più
     * recente per data di creazione.
     */
    public Optional<WorkflowDto> getLastWorkflow(String codiceIpa) {
        val specificWorkflow = conductorClient.getWorkflow(codiceIpa);
        if (specificWorkflow != null && !specificWorkflow.isEmpty()) {
            return ultimo(specificWorkflow);
        }
        return ultimo(conductorClient.getWorkflowCrawlerAmministrazioneTrasparente());
    }

    private static Optional<WorkflowDto> ultimo(List<WorkflowDto> workflows) {
        if (workflows == null) {
            return Optional.empty();
        }
        return workflows.stream().filter(Objects::nonNull).max(ORDINE_WORKFLOW);
    }
}