package dev.santhoshle.term5250.web.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class LocalHostFilterTest {

    @Test
    void acceptsThisComputerWithAndWithoutPort() {
        for (String host : new String[] {"localhost", "localhost:8085", "LOCALHOST:8085",
            "127.0.0.1", "127.0.0.1:8085", "[::1]:8085", "[::1]"}) {
            assertTrue(LocalHostFilter.isLocalHost(host), host);
        }
    }

    @Test
    void refusesOtherNames() {
        for (String host : new String[] {null, "", "evil.example", "evil.example:8085",
            "localhost.evil.example", "127.0.0.1.evil.example", "10.0.0.5:8085", "[::2]"}) {
            assertFalse(LocalHostFilter.isLocalHost(host), String.valueOf(host));
        }
    }

    @Test
    void rebindingRequestGets403AndNeverReachesTheApp() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/terminal");
        request.addHeader("Host", "evil.example:8085");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new LocalHostFilter().doFilter(request, response, chain);

        assertEquals(403, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void localRequestPassesThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.addHeader("Host", "localhost:8085");
        MockFilterChain chain = new MockFilterChain();

        new LocalHostFilter().doFilter(request, new MockHttpServletResponse(), chain);

        assertNotNull(chain.getRequest());
    }
}
