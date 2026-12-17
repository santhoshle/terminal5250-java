package dev.santhoshle.term5250.web.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "tn5250.systems=prod")
@AutoConfigureMockMvc
class SingleSystemIndexTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void indexGoesStraightToTheOnlySystem() throws Exception {
        mockMvc.perform(get("/")).andExpect(redirectedUrl("/terminal?system=prod"));
    }
}
