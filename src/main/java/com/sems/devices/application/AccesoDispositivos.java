package com.sems.devices.application;

import com.sems.organizations.application.AccesoOrganizaciones;
import com.sems.devices.domain.repositories.DeviceBindingRepository;
import com.sems.devices.domain.repositories.DeviceConfigurationRepository;
import com.sems.devices.domain.repositories.DeviceRepository;
import com.sems.shared.security.AccesoUsuario;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Comprueba que el equipo, su configuracion o su vinculo son del usuario.
 *
 * <p>Un equipo se alcanza por ser quien lo dio de alta o por la membresia en
 * el local donde esta. Sin lo segundo, el dueno de un local no podia ver,
 * editar ni retirar un equipo que otro miembro del equipo habia registrado.
 *
 * <p>Un {@code Device} ya guarda a quien pertenece. La configuracion y el
 * vinculo no se preguntan por su propio dueno sino por el del equipo: son
 * detalles de un equipo, y si el equipo es ajeno tambien lo son ellos.
 */
@Component("accesoDispositivos")
@RequiredArgsConstructor
public class AccesoDispositivos {

    private final DeviceRepository devices;
    private final DeviceConfigurationRepository configurations;
    private final DeviceBindingRepository bindings;
    private final AccesoUsuario accesoUsuario;
    private final AccesoOrganizaciones accesoOrganizaciones;

    /** Lectura: quien lo registro o cualquier miembro que alcance su local. */
    @Transactional(readOnly = true)
    public boolean dispositivo(UUID deviceId) {
        if (deviceId == null) {
            return true;
        }
        return devices.findById(deviceId)
                .map(d -> accesoUsuario.esMio(d.getUserId()) || alcanzaLocal(d.getSiteId(), false))
                .orElse(true);
    }

    /**
     * Escritura: quien lo registro o un miembro con rol para modificar su
     * local. Un OPERATOR solo consulta, asi que ve el equipo pero no lo toca.
     */
    @Transactional(readOnly = true)
    public boolean gestionaDispositivo(UUID deviceId) {
        if (deviceId == null) {
            return true;
        }
        return devices.findById(deviceId)
                .map(d -> accesoUsuario.esMio(d.getUserId()) || alcanzaLocal(d.getSiteId(), true))
                .orElse(true);
    }

    private boolean alcanzaLocal(UUID siteId, boolean paraModificar) {
        // local() deja pasar un id nulo o inexistente para que el servicio
        // responda 404; aqui eso no aplica, el equipo existe y su local tambien
        // tendria que existir, asi que un local nulo no concede nada.
        if (siteId == null) {
            return false;
        }
        return paraModificar
                ? accesoOrganizaciones.modificaLocal(siteId.toString())
                : accesoOrganizaciones.local(siteId.toString());
    }

    @Transactional(readOnly = true)
    public boolean dispositivo(String deviceId) {
        UUID id = AccesoUsuario.aUuid(deviceId);
        return id == null || dispositivo(id);
    }

    @Transactional(readOnly = true)
    public boolean configuracion(UUID configurationId) {
        if (configurationId == null) {
            return true;
        }
        return configurations.findById(configurationId)
                .map(c -> gestionaDispositivo(c.getDeviceId()))
                .orElse(true);
    }

    @Transactional(readOnly = true)
    public boolean enlace(UUID bindingId) {
        if (bindingId == null) {
            return true;
        }
        return bindings.findById(bindingId)
                .map(b -> accesoUsuario.esMio(b.getUserId()) || gestionaDispositivo(b.getDeviceId()))
                .orElse(true);
    }
}
