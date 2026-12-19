package dev.santhoshle.term5250.web.config;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Refuses requests whose {@code Host} header is not this computer.
 *
 * <p>Used only when the app is open (no login). A website can make its own name resolve to
 * 127.0.0.1 ("DNS rebinding"); the browser then treats the app as the same origin as that
 * site, so the WebSocket origin check passes. The {@code Host} header still carries the
 * attacker's name, which this filter rejects.</p>
 */
public final class LocalHostFilter extends OncePerRequestFilter {

    private static final Pattern IPV4_LOOPBACK = Pattern.compile("127(\\.\\d{1,3}){3}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String host = request.getHeader("Host");
        // Browsers always send Host; only a non-browser client can omit it, and it is no rebinding risk.
        if (host == null || isLocalHost(host)) {
            chain.doFilter(request, response);
        } else {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                "Open to this computer only: use localhost, or set a login to allow other names");
        }
    }

    /** True for {@code localhost}, {@code 127.x.x.x} and {@code ::1}, with or without a port. */
    static boolean isLocalHost(String hostHeader) {
        if (hostHeader == null || hostHeader.isBlank()) {
            return false;
        }
        String host = hostHeader.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            if (end < 0) {
                return false;
            }
            host = host.substring(1, end);
        } else if (host.indexOf(':') == host.lastIndexOf(':') && host.indexOf(':') >= 0) {
            host = host.substring(0, host.indexOf(':'));
        }
        return host.equals("localhost") || host.equals("::1") || host.equals("0:0:0:0:0:0:0:1")
            || IPV4_LOOPBACK.matcher(host).matches();
    }
}
