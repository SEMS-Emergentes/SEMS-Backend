package com.sems.analytics.application;

import com.sems.devices.interfaces.acl.DevicesAcl;
import com.sems.shared.security.AccesoUsuario;
import com.sems.shared.security.AlcanceDeDatos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recorta la analitica del titular a los locales que ve quien pregunta: la
 * proyeccion por su local, y lo que cuelga de un equipo por el local del equipo.
 *
 * <p>Lo que no nombra ni local ni equipo (recomendaciones de franja horaria del
 * conjunto) no se puede atribuir, asi que un supervisor no lo ve.
 */
@Component
@RequiredArgsConstructor
public class AlcanceAnalitica {

    private final AlcanceDeDatos alcance;
    private final DevicesAcl devices;

    public boolean sinLimite(String ownerUserId) {
        return alcance.localesVisibles(ownerUserId).isEmpty();
    }

    public <T> List<T> porLocal(String ownerUserId, List<T> lista, Function<T, String> localDe) {
        return alcance.filtrar(ownerUserId, lista, i -> AccesoUsuario.aUuid(localDe.apply(i)));
    }

    @Transactional(readOnly = true)
    public <T> List<T> porEquipo(String ownerUserId, List<T> lista, Function<T, String> equipoDe) {
        if (sinLimite(ownerUserId)) {
            return lista;
        }
        Map<String, UUID> localDe = new HashMap<>();
        UUID titular = AccesoUsuario.aUuid(ownerUserId);
        if (titular != null) {
            for (DevicesAcl.DeviceSummary d : devices.devicesOf(titular)) {
                localDe.put(d.deviceId().toString(), d.siteId());
            }
        }
        return alcance.filtrar(ownerUserId, lista, i -> {
            String equipo = equipoDe.apply(i);
            return equipo == null ? null : localDe.get(equipo);
        });
    }
}
