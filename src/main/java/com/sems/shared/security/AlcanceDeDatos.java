package com.sems.shared.security;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Que datos de otra persona puede ver o tocar el usuario autenticado.
 *
 * <p>Medidores, lecturas, equipos, alertas y analitica se guardan a nombre de
 * quien los dio de alta, el titular de la organizacion. Un miembro invitado los
 * consulta con el id de ese titular; esta interfaz decide si puede y, para un
 * SUPERVISOR, a que locales se limita lo que ve.
 *
 * <p>Vive en shared para que cada modulo filtre sus respuestas sin depender del
 * modulo de organizaciones, que es quien la implementa.
 */
public interface AlcanceDeDatos {

    /** Si puede leer los datos guardados a nombre de {@code ownerUserId}. */
    boolean veDatosDe(String ownerUserId);

    /**
     * Si puede dar de alta cosas a nombre de {@code ownerUserId}: el mismo o un
     * miembro con rol para modificar. Lo que se toca concretamente (el local, el
     * equipo) se comprueba aparte.
     */
    boolean actuaPor(String ownerUserId);

    /**
     * Locales a los que se limita lo que ve de {@code ownerUserId}; vacio si no
     * hay limite (es el mismo, un administrador o un miembro de toda la
     * organizacion).
     */
    Optional<Set<UUID>> localesVisibles(String ownerUserId);

    default boolean veDatosDe(UUID ownerUserId) {
        return ownerUserId == null || veDatosDe(ownerUserId.toString());
    }

    default boolean actuaPor(UUID ownerUserId) {
        return ownerUserId == null || actuaPor(ownerUserId.toString());
    }

    /**
     * Deja en la lista solo lo que cae en los locales visibles. Lo que no se
     * puede atribuir a ningun local se quita cuando hay limite: ante la duda, un
     * supervisor no ve datos de otro local.
     */
    default <T> List<T> filtrar(String ownerUserId, List<T> items, Function<T, UUID> localDe) {
        Optional<Set<UUID>> visibles = localesVisibles(ownerUserId);
        if (visibles.isEmpty()) {
            return items;
        }
        Set<UUID> permitidos = visibles.get();
        return items.stream().filter(i -> {
            UUID local = localDe.apply(i);
            return local != null && permitidos.contains(local);
        }).toList();
    }
}
