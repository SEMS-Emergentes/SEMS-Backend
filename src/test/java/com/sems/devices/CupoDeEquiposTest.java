package com.sems.devices;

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
 * El plan limita cuantos equipos admite cada local.
 *
 * <p>El limite solo lo aplicaba la web, asi que desde la app movil o la API un
 * cliente de Starter registraba equipos sin tope.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CupoDeEquiposTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("sin plan rige Starter: diez equipos por local y el undecimo se rechaza")
    void starterAdmiteDiezEquiposPorLocal() throws Exception {
        JsonNode cuenta = cuerpo(mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"emailAddress":"cupo-equipos@energix.test","password":"Energix2026","role":"STAFF"}"""))
                .andReturn());
        String token = cuenta.get("token").asText();
        String userId = cuenta.get("userId").asText();

        String org = cuerpo(ejecutar(token, 201, post("/api/v1/organizations", """
                {"legal_name":"Bodega Equipos SAC","tax_id":"20544444444",
                 "business_type":"CONVENIENCE_STORE","owner_user_id":"%s"}""".formatted(userId))))
                .get("organization_id").asText();
        String local = cuerpo(ejecutar(token, 201, post("/api/v1/organizations/" + org + "/sites", """
                {"site_code":"EQ","name":"Local equipos","contracted_power_kw":30,
                 "tariff_category":"BT5B"}"""))).get("site_id").asText();

        for (int i = 1; i <= 10; i++) {
            ejecutar(token, 201, equipo(userId, local, "EQ-" + i));
        }

        // El mensaje nombra el plan y el cupo, como el de locales, para que la
        // web y la app puedan decir que plan ampliar.
        MvcResult rechazo = ejecutar(token, 409, equipo(userId, local, "EQ-11"));
        assertThat(rechazo.getResponse().getContentAsString())
                .contains("Starter").contains("10 device(s) per site");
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
