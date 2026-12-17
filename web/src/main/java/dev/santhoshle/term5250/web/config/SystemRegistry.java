package dev.santhoshle.term5250.web.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import dev.santhoshle.term5250.core.config.CodePage;

/**
 * Binds the {@code tn5250.systems} / {@code tn5250.system.<id>.*} properties into a
 * validated, immutable {@link SystemDefinition} registry. This is the ONLY source of AS/400
 * host/port information in the application — no code path anywhere accepts a raw host from
 * a browser client.
 */
@Component
@ConfigurationProperties(prefix = "tn5250")
@Validated
public class SystemRegistry {

    private static final Logger log = LoggerFactory.getLogger(SystemRegistry.class);

    private List<String> systems = new ArrayList<>();
    private Map<String, SystemProperties> system = new LinkedHashMap<>();

    private Map<String, SystemDefinition> resolved = Collections.emptyMap();

    public List<String> getSystems() {
        return systems;
    }

    public void setSystems(List<String> systems) {
        this.systems = systems;
    }

    public Map<String, SystemProperties> getSystem() {
        return system;
    }

    public void setSystem(Map<String, SystemProperties> system) {
        this.system = system;
    }

    @PostConstruct
    void validateAndResolve() {
        if (systems == null || systems.isEmpty()) {
            throw new IllegalStateException(
                "tn5250.systems is empty — configure at least one system id in application.properties");
        }

        Map<String, SystemDefinition> built = new LinkedHashMap<>();
        for (String id : systems) {
            SystemProperties props = system.get(id);
            if (props == null) {
                throw new IllegalStateException(
                    "tn5250.systems lists '" + id + "' but tn5250.system." + id + ".* is not configured");
            }
            if (props.getHost() == null || props.getHost().isBlank()) {
                throw new IllegalStateException(
                    "tn5250.system." + id + ".host is required but missing or blank");
            }
            String displayName = (props.getName() == null || props.getName().isBlank()) ? id : props.getName();
            int port = props.getPort() > 0 ? props.getPort() : (props.isTls() ? 992 : 23);
            CodePage codePage = props.getCodepage() != null ? props.getCodepage() : CodePage.EBCDIC_037;

            built.put(id, new SystemDefinition(id, displayName, props.getHost(), port, props.isTls(), codePage));
        }
        this.resolved = Collections.unmodifiableMap(built);
        log.info("Loaded {} tn5250 system definition(s): {}", resolved.size(), resolved.keySet());
    }

    public Collection<SystemDefinition> listSystems() {
        return resolved.values();
    }

    public Optional<SystemDefinition> find(String id) {
        return Optional.ofNullable(resolved.get(id));
    }

    /** Binding target for a single {@code tn5250.system.<id>.*} block. */
    public static class SystemProperties {
        private String name;
        private String host;
        private int port;
        private CodePage codepage;
        private boolean tls;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public CodePage getCodepage() {
            return codepage;
        }

        public void setCodepage(CodePage codepage) {
            this.codepage = codepage;
        }

        public boolean isTls() {
            return tls;
        }

        public void setTls(boolean tls) {
            this.tls = tls;
        }
    }
}
