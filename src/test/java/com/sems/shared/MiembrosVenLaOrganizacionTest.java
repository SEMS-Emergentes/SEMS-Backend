package com.sems.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Un miembro invitado ve los datos de su organizacion con el id del titular.
 *
 * <p>Antes los datos solo se servian a quien los habia registrado, y un
 * operador o una supervisora invitados entraban a un panel vacio.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MiembrosVenLaOrganizacionTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("operador ve todo, supervisora solo su local, un extrano nada")
    void alcancePorRol() throws Exception {
        JsonNode dueno = registrar("titular-miembros@energix.test");
        String td = dueno.get("token").asText();
        String ud = dueno.get("userId").asText();
        String org = cuerpo(ejecutar(td, 201, post("/api/v1/organizations", """
                {"legal_name":"Miembros SAC","tax_id":"20555555571","business_type":"SUPERMARKET",
                 "owner_user_id":"%s"}""".formatted(ud)))).get("organization_id").asText();
        ejecutar(td, 201, post("/api/v1/subscriptions/purchase", """
                {"user_id":"%s","plan_id":"%s","card_number":"4242424242424242","exp_month":12,
                 "exp_year":2035,"cvc":"123"}""".formatted(ud, planBusiness(td))));
        String norte = local(td, org, "NO");
        String sur = local(td, org, "SU");
        String equipoNorte = cuerpo(ejecutar(td, 201, equipo(ud, norte, "N-1"))).get("deviceId").asText();
        ejecutar(td, 201, equipo(ud, sur, "S-1"));

        // Un medidor por local con una lectura cada uno.
        lectura(td, ud, norte, "MED-NO", equipoNorte);
        lectura(td, ud, sur, "MED-SU", null);

        JsonNode operador = registrar("operador-miembros@energix.test");
        JsonNode supervisora = registrar("supervisora-miembros@energix.test");
        JsonNode extrano = registrar("extrano-miembros@energix.test");
        ejecutar(td, 201, post("/api/v1/organizations/" + org + "/members", """
                {"email":"operador-miembros@energix.test","role":"OPERATOR"}"""));
        ejecutar(td, 201, post("/api/v1/organizations/" + org + "/members", """
                {"email":"supervisora-miembros@energix.test","role":"SUPERVISOR","site_id":"%s"}"""
                .formatted(norte)));

        String to = operador.get("token").asText();
        String ts = supervisora.get("token").asText();

        // Las apps sacan el id del titular de "mis organizaciones".
        JsonNode mias = cuerpo(ejecutar(to, 200,
                get("/api/v1/users/" + operador.get("userId").asText() + "/organizations")));
        assertThat(mias.get(0).get("owner_user_id").asText()).isEqualTo(ud);
        assertThat(mias.get(0).get("role").asText()).isEqualTo("OPERATOR");

        assertThat(cuerpo(ejecutar(to, 200, get("/api/v1/device-management/users/" + ud + "/devices")))).hasSize(2);
        assertThat(cuerpo(ejecutar(ts, 200, get("/api/v1/device-management/users/" + ud + "/devices")))).hasSize(1);
        assertThat(cuerpo(ejecutar(to, 200, get("/api/v1/energy-meters/user/" + ud)))).hasSize(2);
        assertThat(cuerpo(ejecutar(ts, 200, get("/api/v1/energy-meters/user/" + ud)))).hasSize(1);
        assertThat(cuerpo(ejecutar(to, 200, get("/api/v1/energy-readings/user/" + ud)))).hasSize(2);
        assertThat(cuerpo(ejecutar(ts, 200, get("/api/v1/energy-readings/user/" + ud)))).hasSize(1);
        // Un aviso de demanda por local: la supervisora ve solo el de su local.
        for (String local : new String[] {norte, sur}) {
            ejecutar(td, 201, post("/api/v1/demand-rules", """
                    {"user_id":"%s","site_id":"%s"}""".formatted(ud, local)));
            ejecutar(td, 200, post("/api/v1/sites/" + local + "/demand-evaluations", """
                    {"demand_kw":100}"""));
        }
        JsonNode avisos = cuerpo(ejecutar(ts, 200, get("/api/v1/users/" + ud + "/alerts")));
        assertThat(avisos).hasSize(1);
        assertThat(avisos.get(0).get("site_id").asText()).isEqualTo(norte);
        assertThat(cuerpo(ejecutar(to, 200, get("/api/v1/users/" + ud + "/alerts")))).hasSize(2);

        // La comparacion entre locales tambien se recorta al local de la supervisora.
        assertThat(cuerpo(ejecutar(ts, 200, get("/api/v1/organizations/" + org + "/site-consumption")))
                .get("sites")).hasSize(1);
        assertThat(cuerpo(ejecutar(to, 200, get("/api/v1/organizations/" + org + "/site-consumption")))
                .get("sites")).hasSize(2);
        // El plan que rige es el del titular.
        assertThat(cuerpo(ejecutar(to, 200, get("/api/v1/subscriptions/users/" + ud))).toString())
                .contains("ACTIVE");

        // Los pagos no: son del titular.
        ejecutar(to, 403, get("/api/v1/payments/user/" + ud));
        ejecutar(extrano.get("token").asText(), 403,
                get("/api/v1/device-management/users/" + ud + "/devices"));

        // La supervisora registra a nombre del titular en su local, no en otro;
        // el operador, solo consulta, no registra.
        ejecutar(ts, 201, equipo(ud, norte, "N-2"));
        ejecutar(ts, 403, equipo(ud, sur, "S-2"));
        ejecutar(to, 403, equipo(ud, norte, "N-3"));
    }

    private void lectura(String token, String titular, String local, String serie, String equipo)
            throws Exception {
        String medidor = cuerpo(ejecutar(token, 201, post("/api/v1/energy-meters", """
                {"user_id":"%s","site_id":"%s","meter_serial":"%s","model":"EM"}"""
                .formatted(titular, local, serie)))).get("id").asText();
        String clave = cuerpo(ejecutar(token, 201,
                MockMvcRequestBuilders.post("/api/v1/energy-meters/" + medidor + "/credential")))
                .get("api_key").asText();
        String momento = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString();
        String equipoJson = equipo == null ? "" : ",\"device_id\":\"" + equipo + "\"";
        MvcResult res = mvc.perform(post("/api/v1/ingest/readings", """
                {"readings":[{"energy_kwh":2,"power_watts":2000,"timestamp":"%s"%s}]}"""
                .formatted(momento, equipoJson)).header("X-Meter-Key", clave)).andReturn();
        assertThat(res.getResponse().getContentAsString()).contains("\"accepted\":1");
    }

    private String planBusiness(String token) throws Exception {
        for (JsonNode plan : cuerpo(ejecutar(token, 200, get("/api/v1/subscription-plans")))) {
            if ("Business".equals(plan.get("Name").asText())) {
                return plan.get("PlanID").asText();
            }
        }
        throw new IllegalStateException("sin plan Business");
    }

    private String local(String token, String org, String codigo) throws Exception {
        return cuerpo(ejecutar(token, 201, post("/api/v1/organizations/" + org + "/sites", """
                {"site_code":"%s","name":"Local %s","contracted_power_kw":30,"tariff_category":"BT5B"}"""
                .formatted(codigo, codigo)))).get("site_id").asText();
    }

    private JsonNode registrar(String correo) throws Exception {
        return cuerpo(mvc.perform(post("/api/v1/auth/register", """
                {"emailAddress":"%s","password":"Energix2026","role":"STAFF"}""".formatted(correo)))
                .andReturn());
    }

    private MockHttpServletRequestBuilder equipo(String userId, String local, String codigo) {
        return post("/api/v1/device-management/devices", """
                {"externalDeviceCode":"%s","userId":"%s","siteId":"%s","deviceName":"Equipo %s",
                 "deviceType":"REFRIGERATOR","connectionProtocol":"WIFI"}"""
                .formatted(codigo, userId, local, codigo));
    }

    private MockHttpServletRequestBuilder get(String ruta) {
        return MockMvcRequestBuilders.get(ruta);
    }

    private MockHttpServletRequestBuilder post(String ruta, String cuerpo) {
        return MockMvcRequestBuilders.post(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    private MvcResult ejecutar(String token, int esperado, MockHttpServletRequestBuilder peticion)
            throws Exception {
        MvcResult res = mvc.perform(peticion.header("Authorization", "Bearer " + token)).andReturn();
        assertThat(res.getResponse().getStatus())
                .as("respuesta: " + res.getResponse().getContentAsString()).isEqualTo(esperado);
        return res;
    }

    private JsonNode cuerpo(MvcResult res) throws Exception {
        return JSON.readTree(res.getResponse().getContentAsString());
    }
}
