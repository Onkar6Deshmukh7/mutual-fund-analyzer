package dev.mfanalyzer.api;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@SpringBootTest(properties={"app.secure-cookies=false", "debug=false"})
@AutoConfigureMockMvc
@ActiveProfiles("hosted-demo")
class HostedDemoTest {
    @Autowired MockMvc mvc;
    @Test void liveContainerModeUsesSampleDataAndBlocksRealUploads() throws Exception {
        mvc.perform(get("/api/config")).andExpect(status().isOk()).andExpect(jsonPath("$.sampleOnly").value(true)).andExpect(jsonPath("$.ephemeral").value(true));
        Cookie session=mvc.perform(post("/api/auth/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"hosted-test-password\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("MF_SESSION");
        mvc.perform(post("/api/demo/reimport").cookie(session).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.added").value(22));
        mvc.perform(post("/api/demo/reimport").cookie(session).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.added").value(0)).andExpect(jsonPath("$.duplicates").value(22));
        mvc.perform(multipart("/api/imports").file(new MockMultipartFile("file","real.pdf","application/pdf","%PDF-".getBytes())).cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("This hosted demonstration accepts sample data only. Choose Explore a sample portfolio."));
        mvc.perform(get("/api/portfolio").cookie(session)).andExpect(status().isOk()).andExpect(jsonPath("$.holdings.length()").value(3));
        mvc.perform(delete("/api/account").cookie(session).with(csrf())).andExpect(status().isOk());
    }
}
