package com.sems.analytics.application;

import com.sems.analytics.domain.repositories.AnalyticsRepositories.AnomalyRepository;
import com.sems.analytics.domain.repositories.AnalyticsRepositories.RecommendationRepository;
import com.sems.shared.security.AccesoUsuario;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Comprueba que la recomendacion o la anomalia son del usuario. */
@Component("accesoAnalitica")
@RequiredArgsConstructor
public class AccesoAnalitica {

    private final RecommendationRepository recommendations;
    private final AnomalyRepository anomalies;
    private final AccesoUsuario accesoUsuario;
    private final com.sems.shared.security.AlcanceDeDatos alcance;
    private final AlcanceAnalitica alcanceAnalitica;

    @Transactional(readOnly = true)
    public boolean recomendacion(UUID recommendationId) {
        if (recommendationId == null) {
            return true;
        }
        return recommendations.findById(recommendationId)
                .map(r -> accesoUsuario.esMio(r.getUserId())
                        || (alcance.actuaPor(r.getUserId()) && !alcanceAnalitica.porLocalOEquipo(r.getUserId(),
                                java.util.List.of(r), x -> x.getSiteId(), x -> x.getDeviceId()).isEmpty()))
                .orElse(true);
    }

    @Transactional(readOnly = true)
    public boolean anomalia(UUID anomalyId) {
        if (anomalyId == null) {
            return true;
        }
        return anomalies.findById(anomalyId)
                .map(a -> accesoUsuario.esMio(a.getUserId()) || atiende(a.getUserId(), a.getDeviceId()))
                .orElse(true);
    }

    /**
     * Aplicar una recomendacion o cerrar una anomalia del titular lo puede hacer
     * tambien quien gestiona su organizacion, siempre que la vea (un supervisor,
     * solo si es de su local).
     */
    private boolean atiende(String titular, String deviceId) {
        if (!alcance.actuaPor(titular)) {
            return false;
        }
        return !alcanceAnalitica.porEquipo(titular, java.util.List.of(deviceId == null ? "" : deviceId),
                d -> d.isEmpty() ? null : d).isEmpty();
    }
}
