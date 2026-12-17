package dev.santhoshle.term5250.web.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.santhoshle.term5250.core.config.CodePage;

/**
 * Exercises {@link SystemRegistry}'s fail-fast @PostConstruct validation directly (no Spring
 * context needed — this is a plain unit test of the binding target's own logic).
 */
class SystemRegistryTest {

    @Test
    void throwsWhenNoSystemsConfigured() {
        SystemRegistry registry = new SystemRegistry();
        registry.setSystems(List.of());

        IllegalStateException ex = assertThrows(IllegalStateException.class, registry::validateAndResolve);
        assertTrue(ex.getMessage().contains("tn5250.systems is empty"));
    }

    @Test
    void throwsWhenListedSystemHasNoPropertiesBlock() {
        SystemRegistry registry = new SystemRegistry();
        registry.setSystems(List.of("ghost"));
        registry.setSystem(new HashMap<>());

        IllegalStateException ex = assertThrows(IllegalStateException.class, registry::validateAndResolve);
        assertTrue(ex.getMessage().contains("ghost"));
    }

    @Test
    void throwsWhenHostIsMissing() {
        SystemRegistry registry = new SystemRegistry();
        registry.setSystems(List.of("prod"));

        SystemRegistry.SystemProperties props = new SystemRegistry.SystemProperties();
        props.setName("Prod");
        Map<String, SystemRegistry.SystemProperties> system = new HashMap<>();
        system.put("prod", props);
        registry.setSystem(system);

        IllegalStateException ex = assertThrows(IllegalStateException.class, registry::validateAndResolve);
        assertTrue(ex.getMessage().contains("host"));
    }

    @Test
    void throwsWhenHostIsBlank() {
        SystemRegistry registry = new SystemRegistry();
        registry.setSystems(List.of("prod"));

        SystemRegistry.SystemProperties props = new SystemRegistry.SystemProperties();
        props.setHost("   ");
        Map<String, SystemRegistry.SystemProperties> system = new HashMap<>();
        system.put("prod", props);
        registry.setSystem(system);

        assertThrows(IllegalStateException.class, registry::validateAndResolve);
    }

    @Test
    void resolvesValidConfigurationApplyingDefaults() {
        SystemRegistry registry = new SystemRegistry();
        registry.setSystems(List.of("prod"));

        SystemRegistry.SystemProperties props = new SystemRegistry.SystemProperties();
        props.setHost("as400.example.com");
        // name, port, codepage left unset -> id/23/EBCDIC_037 defaults expected
        Map<String, SystemRegistry.SystemProperties> system = new HashMap<>();
        system.put("prod", props);
        registry.setSystem(system);

        registry.validateAndResolve();

        assertEquals(1, registry.listSystems().size());
        SystemDefinition def = registry.find("prod").orElseThrow();
        assertEquals("prod", def.id());
        assertEquals("prod", def.displayName());
        assertEquals("as400.example.com", def.host());
        assertEquals(23, def.port());
        assertEquals(CodePage.EBCDIC_037, def.codePage());
        assertFalse(def.useTls());
    }

    @Test
    void tlsSystemDefaultsToPort992WhenPortUnset() {
        SystemRegistry registry = new SystemRegistry();
        registry.setSystems(List.of("secure"));

        SystemRegistry.SystemProperties props = new SystemRegistry.SystemProperties();
        props.setHost("secure.example.com");
        props.setTls(true);
        Map<String, SystemRegistry.SystemProperties> system = new HashMap<>();
        system.put("secure", props);
        registry.setSystem(system);

        registry.validateAndResolve();

        assertEquals(992, registry.find("secure").orElseThrow().port());
    }
}
