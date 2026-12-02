package com.sems.subscriptions.interfaces.acl;

import com.sems.subscriptions.domain.model.entities.PlanFeature;
import com.sems.subscriptions.domain.model.entities.Subscription;
import com.sems.subscriptions.domain.model.entities.SubscriptionPlan;
import com.sems.subscriptions.domain.model.valueobjects.SubscriptionStatus;
import com.sems.subscriptions.domain.repositories.SubscriptionRepositories.PlanRepository;
import com.sems.subscriptions.domain.repositories.SubscriptionRepositories.SubscriptionRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Implementacion de la capa anticorrupcion de suscripciones. */
@Service
@RequiredArgsConstructor
public class SubscriptionsAclImpl implements SubscriptionsAcl {

    /** Caracteristica del plan que declara cuantos locales incluye. */
    private static final String SITES_LIMIT = "SITES_LIMIT";

    /** Caracteristica del plan que declara cuantos equipos admite cada local. */
    private static final String DEVICES_PER_SITE_LIMIT = "DEVICES_PER_SITE_LIMIT";

    /** Valor con el que un plan declara que no tiene tope. */
    private static final String SIN_TOPE = "unlimited";

    /** Plan que rige a quien todavia no tiene una suscripcion activa. */
    private static final String PLAN_GRATUITO = "Starter";

    private final SubscriptionRepository subscriptions;
    private final PlanRepository plans;

    @Override
    @Transactional(readOnly = true)
    public Optional<SiteAllowance> siteAllowanceFor(UUID userId) {
        return limiteVigente(userId, SITES_LIMIT)
                .map(l -> new SiteAllowance(l.cantidad(), l.plan()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeviceAllowance> deviceAllowanceFor(UUID userId) {
        return limiteVigente(userId, DEVICES_PER_SITE_LIMIT)
                .map(l -> new DeviceAllowance(l.cantidad(), l.plan()));
    }

    /** Un tope numerico declarado por el plan y el nombre del plan que lo declara. */
    private record Limite(int cantidad, String plan) {
    }

    /**
     * Tope que impone el plan vigente del usuario para una caracteristica.
     *
     * <p>Los locales y los equipos por local se limitan igual, asi que la regla
     * vive en un solo sitio: antes el cupo de equipos solo lo aplicaba la web y
     * desde la app o la API se podia pasar sin problema.
     */
    private Optional<Limite> limiteVigente(UUID userId, String caracteristica) {
        if (userId == null) {
            return Optional.empty();
        }
        var activos = subscriptions.findByUserId(userId.toString()).stream()
                .filter(s -> s.getStatus() == SubscriptionStatus.ACTIVE)
                .map(Subscription::getPlanId)
                .map(plans::findById)
                .flatMap(Optional::stream)
                .toList();
        if (activos.isEmpty()) {
            // Sin suscripcion activa (cuenta recien creada o plan cancelado) se
            // aplica el plan gratuito: antes no habia cupo y se podian abrir
            // locales sin limite, justo lo contrario de lo que promete Starter.
            return plans.findByName(PLAN_GRATUITO).flatMap(p -> limiteDelPlan(p, caracteristica));
        }
        // Un plan activo sin tope gana a cualquier cupo: quien paga Enterprise
        // no debe quedar limitado por una suscripcion antigua que siga activa.
        if (activos.stream().map(p -> limiteDelPlan(p, caracteristica)).anyMatch(Optional::isEmpty)) {
            return Optional.empty();
        }
        return activos.stream()
                .map(p -> limiteDelPlan(p, caracteristica))
                .flatMap(Optional::stream)
                // Si alguien tiene varias suscripciones activas, manda la mas
                // generosa: cobrarle dos planes y aplicarle el menor seria
                // indefendible.
                .max((a, b) -> Integer.compare(a.cantidad(), b.cantidad()));
    }

    private Optional<Limite> limiteDelPlan(SubscriptionPlan plan, String caracteristica) {
        return plan.getPlanFeatures().stream()
                .filter(f -> caracteristica.equals(f.getFeatureCode()))
                .map(PlanFeature::getFeatureValue)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .flatMap(valor -> aLimite(valor, plan.getName()));
    }

    private Optional<Limite> aLimite(String valor, String nombreDelPlan) {
        String limpio = valor.trim();
        if (SIN_TOPE.equalsIgnoreCase(limpio)) {
            return Optional.empty();
        }
        try {
            int incluidos = Integer.parseInt(limpio);
            // Un cupo de cero o negativo no significa "ninguno": significa que
            // el dato esta mal, y un dato mal puesto no debe impedir operar.
            return incluidos > 0
                    ? Optional.of(new Limite(incluidos, nombreDelPlan))
                    : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
