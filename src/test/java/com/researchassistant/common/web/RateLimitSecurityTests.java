package com.researchassistant.common.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class RateLimitSecurityTests {
    @ParameterizedTest
    @ValueSource(strings={"/api/v1/workspaces/fixture/billing/initialize","/api/v1/workspaces/fixture/billing/promotions/validate","/api/v1/billing/payment-intents/fixture/retry","/api/v1/billing/payment-attempts/by-reference/fixture","/api/v1/billing/paystack/callback","/api/v1/billing/webhooks/paystack","/api/v1/workspaces/fixture/ai-credits"})
    void highRiskBillingPathsUseSensitiveBudgetAndCannotSpoofPeer(String path) throws Exception {
        var filter=new InMemoryRateLimitFilter(new RateLimitProperties(true,100,1));
        var calls=new AtomicInteger();var first=request("198.51.100.1");first.setRequestURI(path);
        filter.doFilter(first,new MockHttpServletResponse(),(req,res)->calls.incrementAndGet());
        var second=request("198.51.100.2");second.setRequestURI(path);var rejected=new MockHttpServletResponse();
        filter.doFilter(second,rejected,(req,res)->calls.incrementAndGet());
        assertEquals(429,rejected.getStatus());assertEquals(1,calls.get());
    }
    @Test
    void spoofedForwardedAddressesCannotResetAuthenticationLimit() throws Exception {
        var filter = new InMemoryRateLimitFilter(new RateLimitProperties(true, 10, 1));
        var calls = new AtomicInteger();
        var first = request("198.51.100.1");
        var response = new MockHttpServletResponse();
        filter.doFilter(first, response, (req, res) -> calls.incrementAndGet());
        assertEquals(200, response.getStatus());
        response = new MockHttpServletResponse();
        filter.doFilter(request("198.51.100.2"), response, (req, res) -> calls.incrementAndGet());
        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("RATE_LIMITED"));
        assertEquals(1, calls.get());
    }

    @Test
    void separatePeersHaveSeparateBudgets() throws Exception {
        var filter = new InMemoryRateLimitFilter(new RateLimitProperties(true, 10, 1));
        var calls = new AtomicInteger();
        filter.doFilter(request("ignored"), new MockHttpServletResponse(), (req, res) -> calls.incrementAndGet());
        var other = request("ignored");
        other.setRemoteAddr("192.0.2.2");
        filter.doFilter(other, new MockHttpServletResponse(), (req, res) -> calls.incrementAndGet());
        assertEquals(2, calls.get());
    }

    private MockHttpServletRequest request(String forwarded) {
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setRemoteAddr("192.0.2.1");
        request.addHeader("X-Forwarded-For", forwarded);
        return request;
    }
}
