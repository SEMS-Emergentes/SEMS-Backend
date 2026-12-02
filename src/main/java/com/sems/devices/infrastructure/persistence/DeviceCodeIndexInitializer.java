package com.sems.devices.infrastructure.persistence;

import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Lleva a la base la regla del codigo de equipo: unico por local y solo entre
 * los equipos que no se han retirado.
 *
 * <p>{@code ddl-auto=update} crea indices nuevos pero nunca borra los viejos,
 * asi que el indice unico global que habia antes seguiria rechazando el mismo
 * codigo en otra empresa aunque la entidad ya no lo declare. Se borra aqui y se
 * reemplaza por un indice parcial, que JPA no sabe expresar.
 *
 * <p>Solo corre sobre PostgreSQL; las pruebas usan H2 y alli basta la
 * comprobacion del servicio. Si el indice no se puede crear avisa y sigue, para
 * no dejar la aplicacion sin levantar por un dato duplicado.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceCodeIndexInitializer implements ApplicationRunner {

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        if (!esPostgres(jdbc)) {
            return;
        }
        try {
            // Hibernate lo creo como restriccion unica, no como indice suelto, y
            // Postgres no deja borrar el indice mientras la restriccion exista.
            jdbc.execute("ALTER TABLE dm_devices DROP CONSTRAINT IF EXISTS idx_dm_devices_external");
            jdbc.execute("DROP INDEX IF EXISTS idx_dm_devices_external");
            jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_dm_devices_site_code_active"
                    + " ON dm_devices (site_id, lower(external_device_code))"
                    + " WHERE status <> 'REMOVED'");
        } catch (RuntimeException e) {
            log.warn("No se pudo ajustar el indice del codigo de equipo: {}", e.getMessage());
        }
    }

    private boolean esPostgres(JdbcTemplate jdbc) {
        try {
            String producto = jdbc.execute((ConnectionCallback<String>) c ->
                    c.getMetaData().getDatabaseProductName());
            return producto != null && producto.toLowerCase().contains("postgres");
        } catch (RuntimeException e) {
            return false;
        }
    }
}
