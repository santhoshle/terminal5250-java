package dev.santhoshle.term5250.web.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"tn5250.web.username=bob", "tn5250.web.password=secret"})
@AutoConfigureMockMvc
class LoginRequiredTest {

    @Autowired
    private MockMvc mockMvc;

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder()
            .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void pagesAndApiNeedTheLogin() throws Exception {
        mockMvc.perform(get("/api/systems")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRefused() throws Exception {
        mockMvc.perform(get("/api/systems").header("Authorization", basic("bob", "wrong"))).andExpect(status().isUnauthorized());
    }

    @Test
    void rightPasswordIsAccepted() throws Exception {
        mockMvc.perform(get("/api/systems").header("Authorization", basic("bob", "secret"))).andExpect(status().isOk());
    }
}
