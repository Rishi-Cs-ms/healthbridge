package com.healthbridge.healthbridge.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.servlet.ServletException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    @Test
    void generatesAndEchoesCorrelationIdAndRemovesMdcValueAfterRequest() throws Exception {
        CorrelationIdFilter filter = new CorrelationIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] correlationIdSeenInRequest = new String[1];

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            correlationIdSeenInRequest[0] = MDC.get("correlationId");
            assertNotNull(correlationIdSeenInRequest[0]);
        });

        assertEquals(correlationIdSeenInRequest[0], response.getHeader("X-Correlation-Id"));
        assertEquals(correlationIdSeenInRequest[0], request.getAttribute("correlationId"));
        assertNotNull(UUID.fromString(correlationIdSeenInRequest[0]));
        assertNull(MDC.get("correlationId"));
    }

    @Test
    void echoesProvidedCorrelationIdAndRemovesMdcValueAfterRequest() throws Exception {
        CorrelationIdFilter filter = new CorrelationIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-Id", "client-correlation-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) ->
                assertEquals("client-correlation-123", MDC.get("correlationId")));

        assertEquals("client-correlation-123", response.getHeader("X-Correlation-Id"));
        assertNull(MDC.get("correlationId"));
    }

    @Test
    void removesMdcValueWhenRequestChainThrows() {
        CorrelationIdFilter filter = new CorrelationIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(ServletException.class, () -> filter.doFilter(
                request,
                response,
                (servletRequest, servletResponse) -> {
                    assertNotNull(MDC.get("correlationId"));
                    throw new ServletException("request failed");
                }));

        assertNull(MDC.get("correlationId"));
    }
}
