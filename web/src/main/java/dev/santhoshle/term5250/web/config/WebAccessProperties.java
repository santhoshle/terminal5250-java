package dev.santhoshle.term5250.web.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Who may use the web client and how much of it: {@code tn5250.web.*} properties.
 */
@Component
@ConfigurationProperties(prefix = "tn5250.web")
public class WebAccessProperties {

    private String username = "";
    private String password = "";
    private List<String> allowedOrigins = new ArrayList<>();
    private int maxSessions = 20;

    /** True when a login is required. */
    public boolean authEnabled() {
        return !username.isBlank() && !password.isBlank();
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username == null ? "" : username;
    }

    /** Plain text, or an encoded value such as {@code {bcrypt}$2a$...}. */
    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password == null ? "" : password;
    }

    /** Origins, besides the page's own, that may open the terminal WebSocket. */
    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins == null ? new ArrayList<>() : allowedOrigins;
    }

    public int getMaxSessions() {
        return maxSessions;
    }

    public void setMaxSessions(int maxSessions) {
        this.maxSessions = maxSessions;
    }
}
