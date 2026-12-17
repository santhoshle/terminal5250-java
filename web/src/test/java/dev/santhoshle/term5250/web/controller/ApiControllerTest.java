package dev.santhoshle.term5250.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import dev.santhoshle.term5250.web.dto.SystemDto;

/**
 * Exercises {@link ApiController} against the default application.properties system list
 * (prod/dev/training, all *.example.com placeholders — no live AS/400 connection is made by
 * any of these endpoints).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiControllerTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void listSystemsReturnsConfiguredSystemsWithoutHostOrPort() {
        ResponseEntity<SystemDto[]> response = restTemplate.getForEntity("/api/systems", SystemDto[].class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        SystemDto[] systems = response.getBody();
        assertNotNull(systems);
        assertEquals(3, systems.length);
        for (SystemDto dto : systems) {
            assertNotNull(dto.id());
            assertNotNull(dto.displayName());
            assertNull(dto.host());
            assertNull(dto.port());
        }
    }

    @Test
    void getSystemReturnsDetailForKnownId() {
        ResponseEntity<SystemDto> response = restTemplate.getForEntity("/api/systems/prod", SystemDto.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        SystemDto body = response.getBody();
        assertNotNull(body);
        assertEquals("prod", body.id());
        assertEquals("as400-prod.example.com", body.host());
        assertEquals(23, body.port());
    }

    @Test
    void getSystemReturns404ForUnknownId() {
        ResponseEntity<SystemDto> response = restTemplate.getForEntity("/api/systems/nonexistent", SystemDto.class);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void healthReportsUpWithActiveSessionCount() {
        ResponseEntity<Map> response = restTemplate.getForEntity("/api/health", Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        Map body = response.getBody();
        assertNotNull(body);
        assertEquals("UP", body.get("status"));
        assertTrue(body.get("activeSessions") instanceof Number);
        assertEquals(0, ((Number) body.get("activeSessions")).intValue());
    }
}
