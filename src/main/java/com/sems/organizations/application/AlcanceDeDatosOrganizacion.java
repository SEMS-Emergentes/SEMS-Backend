package com.sems.organizations.application;

import com.sems.organizations.domain.model.entities.Membership;
import com.sems.organizations.domain.repositories.MembershipRepository;
import com.sems.shared.security.AccesoUsuario;
import com.sems.shared.security.AlcanceDeDatos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementa {@link AlcanceDeDatos} con las membresias: alguien ve los datos de
 * un titular cuando comparte con el una organizacion en la que el titular es
 * ORG_ADMIN.
 */
@Component("alcanceDeDatos")
@RequiredArgsConstructor
public class AlcanceDeDatosOrganizacion implements AlcanceDeDatos {

    private final MembershipRepository memberships;
    private final AccesoUsuario accesoUsuario;

    @Override
    @Transactional(readOnly = true)
    public boolean veDatosDe(String ownerUserId) {
        if (accesoUsuario.esMio(ownerUserId)) {
            return true;
        }
        return !vinculosConElTitular(ownerUserId).isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean actuaPor(String ownerUserId) {
        if (accesoUsuario.esMio(ownerUserId)) {
            return true;
        }
        return vinculosConElTitular(ownerUserId).stream().anyMatch(Membership::puedeModificar);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Set<UUID>> localesVisibles(String ownerUserId) {
        if (accesoUsuario.esMio(ownerUserId)) {
            return Optional.empty();
        }
        List<Membership> vinculos = vinculosConElTitular(ownerUserId);
        // Basta un vinculo sin local (ORG_ADMIN u OPERATOR de toda la
        // organizacion) para verlo todo. Sin ninguno, nada: veDatosDe ya habra
        // cortado la peticion antes, esto es solo por si alguien lo llama suelto.
        if (vinculos.isEmpty()) {
            return Optional.of(Set.of());
        }
        if (vinculos.stream().anyMatch(m -> m.getSiteId() == null)) {
            return Optional.empty();
        }
        return Optional.of(vinculos.stream().map(Membership::getSiteId)
                .collect(java.util.stream.Collectors.toSet()));
    }

    /** Membresias vigentes del usuario actual en organizaciones que el titular administra. */
    private List<Membership> vinculosConElTitular(String ownerUserId) {
        UUID titular = AccesoUsuario.aUuid(ownerUserId);
        Optional<UUID> yo = accesoUsuario.actual();
        if (titular == null || yo.isEmpty()) {
            return List.of();
        }
        Set<UUID> administradas = memberships.findByUserId(titular).stream()
                .filter(Membership::puedeAdministrarLaOrganizacion)
                .map(Membership::getOrganizationId)
                .collect(java.util.stream.Collectors.toSet());
        if (administradas.isEmpty()) {
            return List.of();
        }
        return memberships.findByUserId(yo.get()).stream()
                .filter(Membership::isActive)
                .filter(m -> administradas.contains(m.getOrganizationId()))
                .toList();
    }
}
