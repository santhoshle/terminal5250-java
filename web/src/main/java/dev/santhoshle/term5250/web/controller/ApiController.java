package dev.santhoshle.term5250.web.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import dev.santhoshle.term5250.web.config.SystemRegistry;
import dev.santhoshle.term5250.web.dto.SystemDto;
import dev.santhoshle.term5250.web.websocket.TerminalWebSocketHandler;

@RestController
public class ApiController {

    private final SystemRegistry systemRegistry;
    private final TerminalWebSocketHandler terminalWebSocketHandler;

    public ApiController(SystemRegistry systemRegistry, TerminalWebSocketHandler terminalWebSocketHandler) {
        this.systemRegistry = systemRegistry;
        this.terminalWebSocketHandler = terminalWebSocketHandler;
    }

    @GetMapping("/api/systems")
    public List<SystemDto> listSystems() {
        return systemRegistry.listSystems().stream()
            .map(s -> SystemDto.summary(s.id(), s.displayName()))
            .toList();
    }

    @GetMapping("/api/systems/{id}")
    public ResponseEntity<SystemDto> getSystem(@PathVariable String id) {
        return systemRegistry.find(id)
            .map(s -> ResponseEntity.ok(SystemDto.detail(s.id(), s.displayName(), s.host(), s.port())))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        return Map.of(
            "status", "UP",
            "activeSessions", terminalWebSocketHandler.activeSessionCount());
    }
}
