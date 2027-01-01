package in.dishdash.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ConfigServerTest {
    @Autowired
    MockMvc mvc;

    @Test
    void servesSettingsOnlyToOurServices() throws Exception {
        mvc.perform(get("/order-service/production")).andExpect(status().isUnauthorized());
        mvc.perform(get("/order-service/production").with(httpBasic("dishdash", "dev-only-config-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propertySources.length()").value(2))
                .andExpect(jsonPath("$.propertySources[0].source['management.tracing.sampling.probability']")
                        .value(0.1));
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }
}
