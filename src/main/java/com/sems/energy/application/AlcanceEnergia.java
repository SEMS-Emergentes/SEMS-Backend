package com.sems.energy.application;

import com.sems.energy.domain.model.entities.DeviceConsumption;
import com.sems.energy.domain.model.entities.EnergyMeter;
import com.sems.energy.domain.model.entities.EnergyReading;
import com.sems.energy.domain.repositories.EnergyMeterRepository;
import com.sems.shared.security.AccesoUsuario;
import com.sems.shared.security.AlcanceDeDatos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recorta medidores, lecturas y consumos del titular a los locales que ve
 * quien pregunta. Las lecturas y los consumos no guardan el local, asi que se
 * resuelve por el medidor que los midio.
 */
@Component
@RequiredArgsConstructor
public class AlcanceEnergia {

    private final AlcanceDeDatos alcance;
    private final EnergyMeterRepository meters;

    public List<EnergyMeter> medidores(String ownerUserId, List<EnergyMeter> lista) {
        return alcance.filtrar(ownerUserId, lista, m -> AccesoUsuario.aUuid(m.getSiteId()));
    }

    @Transactional(readOnly = true)
    public List<EnergyReading> lecturas(String ownerUserId, List<EnergyReading> lista) {
        if (alcance.localesVisibles(ownerUserId).isEmpty()) {
            return lista;
        }
        Map<String, UUID> localDe = localPorMedidor(ownerUserId);
        return alcance.filtrar(ownerUserId, lista,
                r -> r.getMeterId() == null ? null : localDe.get(r.getMeterId()));
    }

    @Transactional(readOnly = true)
    public List<DeviceConsumption> consumos(String ownerUserId, List<DeviceConsumption> lista) {
        if (alcance.localesVisibles(ownerUserId).isEmpty()) {
            return lista;
        }
        Map<String, UUID> localDe = localPorMedidor(ownerUserId);
        return alcance.filtrar(ownerUserId, lista,
                c -> c.getMeterId() == null ? null : localDe.get(c.getMeterId()));
    }

    /** Las lecturas guardan el medidor por su id o por su serie; se indexan ambos. */
    private Map<String, UUID> localPorMedidor(String ownerUserId) {
        Map<String, UUID> localDe = new HashMap<>();
        for (EnergyMeter m : meters.findByUserId(ownerUserId)) {
            UUID local = AccesoUsuario.aUuid(m.getSiteId());
            localDe.put(m.getId().toString(), local);
            if (m.getMeterSerial() != null) {
                localDe.put(m.getMeterSerial(), local);
            }
        }
        return localDe;
    }
}
