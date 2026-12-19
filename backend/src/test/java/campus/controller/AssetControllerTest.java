package campus.controller;

import campus.config.SecurityConfig;
import campus.repository.AssetRepository;
import campus.repository.UserRepository;
import campus.service.AssetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AssetController.class)
@Import(SecurityConfig.class)
class AssetControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean AssetService service;
    @MockitoBean AssetRepository assets;
    @MockitoBean UserRepository users;

    @Test void anonymousCannotLookup() throws Exception {
        mvc.perform(get("/api/assets/DR-004")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test void userCanOnlySeeLabel() throws Exception {
        when(service.lookup("DR-004",false)).thenReturn(
                new AssetRepository.Label(4,"DR-004","阳台推拉门","普陀·中北7舍","206","门窗"));
        mvc.perform(get("/api/assets/DR-004").with(user("student")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.room").value("206"))
                .andExpect(jsonPath("$.cost").doesNotExist());
        for (String path : new String[]{"/api/admin/assets","/api/admin/assets/4/history","/api/docs","/api/ops/metrics"}) {
            mvc.perform(get(path).with(user("student"))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(assets);
    }

    @Test void writesNeedRoleAndCsrf() throws Exception {
        mvc.perform(post("/api/admin/assets").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/assets").with(user("student")).with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
        mvc.perform(get("/api/admin/assets/4/history").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        verify(assets).history(4);
    }
}
