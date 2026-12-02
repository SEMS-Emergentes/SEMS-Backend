package com.sems.alerts.application;

import com.sems.devices.interfaces.acl.DevicesAcl;
import com.sems.shared.security.AlcanceDeDatos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recorta alertas, umbrales y reglas del titular a los locales que ve quien
 * pregunta. Estas piezas cuelgan de un equipo, asi que el local sale del equipo.
 *
 * <p>El aviso de demanda no tiene equipo: guarda el local directamente. Lo que
 * no tiene ni lo uno ni lo otro se le oculta a un supervisor, por prudencia.
 */
@Component
@RequiredArgsConstructor
public class AlcanceAlertas {

    private final AlcanceDeDatos alcance;
    private final DevicesAcl devices;

    @Transactional(readOnly = true)
    public <T> List<T> filtrar(UUID ownerUserId, List<T> lista, Function<T, UUID> equipoDe) {
        return filtrar(ownerUserId, lista, i -> null, equipoDe);
    }

    /** Lo que trae local (el aviso de demanda) se filtra por el; lo demas, por su equipo. */
    @Transactional(readOnly = true)
    public <T> List<T> filtrar(UUID ownerUserId, List<T> lista, Function<T, UUID> localDirecto,
                               Function<T, UUID> equipoDe) {
        String owner = ownerUserId.toString();
        if (alcance.localesVisibles(owner).isEmpty()) {
            return lista;
        }
        Map<UUID, UUID> localDe = localPorEquipo(ownerUserId);
        return alcance.filtrar(owner, lista, i -> {
            UUID local = localDirecto.apply(i);
            if (local != null) {
                return local;
            }
            UUID equipo = equipoDe.apply(i);
            return equipo == null ? null : localDe.get(equipo);
        });
    }

    /** Si quien pregunta puede atender (reconocer, resolver) una alerta de este equipo. */
    @Transactional(readOnly = true)
    public boolean atiende(UUID ownerUserId, UUID siteId, UUID deviceId) {
        String owner = ownerUserId.toString();
        if (!alcance.actuaPor(owner)) {
            return false;
        }
        Optional<Set<UUID>> visibles = alcance.localesVisibles(owner);
        if (visibles.isEmpty()) {
            return true;
        }
        UUID local = siteId != null ? siteId
                : deviceId == null ? null : localPorEquipo(ownerUserId).get(deviceId);
        return local != null && visibles.get().contains(local);
    }

    private Map<UUID, UUID> localPorEquipo(UUID ownerUserId) {
        Map<UUID, UUID> localDe = new HashMap<>();
        for (DevicesAcl.DeviceSummary d : devices.devicesOf(ownerUserId)) {
            localDe.put(d.deviceId(), d.siteId());
        }
        return localDe;
    }
}
