package com.sems.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Lo que una cuenta puede hacer sobre los locales y equipos de otra.
 *
 * <p>Las lecturas ya estaban cerradas, pero varias altas solo comprobaban el
 * userId del cuerpo y no el local o el equipo al que apuntaban.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccesoEntreCuentasTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("el registro publico ignora el rol pedido y crea siempre STAFF")
    void elRegistroNoConcedeAdmin() throws Exception {
        JsonNode cuenta = registrar("quiere-ser-admin@energix.test", "ADMIN");
        assertThat(cuenta.get("roles").toString()).contains("STAFF").doesNotContain("ADMIN");
        ejecutar(cuenta.get("token").asText(), 403, MockMvcRequestBuilders.get("/api/v1/users"));
    }

    @Test
    @DisplayName("un extrano no puede colgar equipos, medidores ni reglas en un local ajeno")
    void unExtranoNoEscribeEnUnLocalAjeno() throws Exception {
        JsonNode dueno = registrar("dueno-acceso@energix.test", "STAFF");
        String td = dueno.get("token").asText();
        String ud = dueno.get("userId").asText();
        String org = cuerpo(ejecutar(td, 201, post("/api/v1/organizations", """
                {"legal_name":"Acceso SAC","tax_id":"20555555551","business_type":"SUPERMARKET",
                 "owner_user_id":"%s"}""".formatted(ud)))).get("organization_id").asText();
        String local = cuerpo(ejecutar(td, 201, post("/api/v1/organizations/" + org + "/sites", """
                {"site_code":"AC","name":"Local acceso","contracted_power_kw":30,"tariff_category":"BT5B"}""")))
                .get("site_id").asText();
        String equipo = cuerpo(ejecutar(td, 201, equipo(ud, local, "AC-1"))).get("deviceId").asText();

        JsonNode extrano = registrar("extrano-acceso@energix.test", "STAFF");
        String te = extrano.get("token").asText();
        String ue = extrano.get("userId").asText();

        ejecutar(te, 403, equipo(ue, local, "AC-X"));
        ejecutar(te, 403, post("/api/v1/energy-meters", """
                {"user_id":"%s","site_id":"%s","meter_serial":"AC-M-X","model":"EM"}""".formatted(ue, local)));
        ejecutar(te, 403, post("/api/v1/thresholds", """
                {"user_id":"%s","device_id":"%s","threshold_name":"x","metric":"POWER",
                 "operator":"GREATER_THAN","threshold_value":1}""".formatted(ue, equipo)));
        ejecutar(te, 403, post("/api/v1/inactivity-rules", """
                {"user_id":"%s","device_id":"%s","rule_name":"x","max_inactive_minutes":5}"""
                .formatted(ue, equipo)));
        ejecutar(te, 403, post("/api/v1/demand-rules", """
                {"user_id":"%s","site_id":"%s"}""".formatted(ue, local)));
    }

    @Test
    @DisplayName("el operador consulta pero no da de alta; el dueno gestiona lo que otro registro en su local")
    void rolesDentroDeLaOrganizacion() throws Exception {
        JsonNode dueno = registrar("dueno-roles@energix.test", "STAFF");
        String td = dueno.get("token").asText();
        String ud = dueno.get("userId").asText();
        String org = cuerpo(ejecutar(td, 201, post("/api/v1/organizations", """
                {"legal_name":"Roles SAC","tax_id":"20555555552","business_type":"SUPERMARKET",
                 "owner_user_id":"%s"}""".formatted(ud)))).get("organization_id").asText();
        String local = cuerpo(ejecutar(td, 201, post("/api/v1/organizations/" + org + "/sites", """
                {"site_code":"RO","name":"Local roles","contracted_power_kw":30,"tariff_category":"BT5B"}""")))
                .get("site_id").asText();

        JsonNode operador = registrar("operador-roles@energix.test", "STAFF");
        JsonNode supervisor = registrar("supervisor-roles@energix.test", "STAFF");
        ejecutar(td, 201, post("/api/v1/organizations/" + org + "/members", """
                {"email":"operador-roles@energix.test","role":"OPERATOR"}"""));
        ejecutar(td, 201, post("/api/v1/organizations/" + org + "/members", """
                {"email":"supervisor-roles@energix.test","role":"SUPERVISOR","site_id":"%s"}""".formatted(local)));

        ejecutar(operador.get("token").asText(), 403,
                equipo(operador.get("userId").asText(), local, "RO-OP"));
        String delSupervisor = cuerpo(ejecutar(supervisor.get("token").asText(), 201,
                equipo(supervisor.get("userId").asText(), local, "RO-SUP"))).get("deviceId").asText();

        ejecutar(operador.get("token").asText(), 200,
                MockMvcRequestBuilders.get("/api/v1/device-management/devices/" + delSupervisor));
        ejecutar(operador.get("token").asText(), 403,
                MockMvcRequestBuilders.delete("/api/v1/device-management/devices/" + delSupervisor));
        ejecutar(td, 204, MockMvcRequestBuilders.delete("/api/v1/device-management/devices/" + delSupervisor));
    }

    @Test
    @DisplayName("quien ya administra una organizacion no abre otra para sumar locales")
    void unaOrganizacionPorAdministrador() throws Exception {
        JsonNode dueno = registrar("dos-orgs@energix.test", "STAFF");
        String td = dueno.get("token").asText();
        String ud = dueno.get("userId").asText();
        ejecutar(td, 201, post("/api/v1/organizations", """
                {"legal_name":"Primera SAC","tax_id":"20555555553","business_type":"SUPERMARKET",
                 "owner_user_id":"%s"}""".formatted(ud)));
        ejecutar(td, 409, post("/api/v1/organizations", """
                {"legal_name":"Segunda SAC","tax_id":"20555555554","business_type":"SUPERMARKET",
                 "owner_user_id":"%s"}""".formatted(ud)));
    }

    @Test
    @DisplayName("el codigo de equipo se repite entre empresas y se reutiliza tras dar de baja")
    void codigoDeEquipoPorLocal() throws Exception {
        String[] a = cuentaConLocal("codigo-a@energix.test", "20555555561", "CA");
        String[] b = cuentaConLocal("codigo-b@energix.test", "20555555562", "CB");
        String equipo = cuerpo(ejecutar(a[0], 201, equipo(a[1], a[2], "EQ-001"))).get("deviceId").asText();
        ejecutar(b[0], 201, equipo(b[1], b[2], "EQ-001"));
        ejecutar(a[0], 409, equipo(a[1], a[2], "eq-001"));
        ejecutar(a[0], 204, MockMvcRequestBuilders.delete("/api/v1/device-management/devices/" + equipo));
        ejecutar(a[0], 201, equipo(a[1], a[2], "EQ-001"));
    }

    /** Devuelve token, userId y el id del local recien creado. */
    private String[] cuentaConLocal(String correo, String ruc, String codigo) throws Exception {
        JsonNode cuenta = registrar(correo, "STAFF");
        String t = cuenta.get("token").asText();
        String u = cuenta.get("userId").asText();
        String org = cuerpo(ejecutar(t, 201, post("/api/v1/organizations", """
                {"legal_name":"Codigo %s SAC","tax_id":"%s","business_type":"SUPERMARKET",
                 "owner_user_id":"%s"}""".formatted(codigo, ruc, u)))).get("organization_id").asText();
        String local = cuerpo(ejecutar(t, 201, post("/api/v1/organizations/" + org + "/sites", """
                {"site_code":"%s","name":"Local %s","contracted_power_kw":30,"tariff_category":"BT5B"}"""
                .formatted(codigo, codigo)))).get("site_id").asText();
        return new String[] {t, u, local};
    }

    @Test
    @DisplayName("un parametro obligatorio ausente responde 400, no 500")
    void parametroAusente() throws Exception {
        JsonNode cuenta = registrar("parametros@energix.test", "STAFF");
        ejecutar(cuenta.get("token").asText(), 400,
                MockMvcRequestBuilders.get("/api/v1/energy-readings/range")
                        .param("userId", cuenta.get("userId").asText()));
    }

    private JsonNode registrar(String correo, String rol) throws Exception {
        return cuerpo(mvc.perform(post("/api/v1/auth/register", """
                {"emailAddress":"%s","password":"Energix2026","role":"%s"}""".formatted(correo, rol)))
                .andReturn());
    }

    private MockHttpServletRequestBuilder equipo(String userId, String local, String codigo) {
        return post("/api/v1/device-management/devices", """
                {"externalDeviceCode":"%s","userId":"%s","siteId":"%s","deviceName":"Equipo %s",
                 "deviceType":"REFRIGERATOR","connectionProtocol":"WIFI"}"""
                .formatted(codigo, userId, local, codigo));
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
