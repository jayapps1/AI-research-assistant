package com.researchassistant.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.common.error.CodedApiException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import java.time.Duration;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class PaystackBoundaryHardeningTest {
    PaymentProperties settings; PaystackClient client; MockRestServiceServer server;
    @BeforeEach void setup(){
        settings=new PaymentProperties(true,PaymentEnvironment.TEST,"sk_test_"+UUID.randomUUID(),null,"http://localhost",false,Duration.ofSeconds(1),Duration.ofSeconds(1),5,null,null,null);
        var builder=spy(RestClient.builder());server=MockRestServiceServer.bindTo(builder).build();
        doReturn(builder).when(builder).requestFactory(isA(SimpleClientHttpRequestFactory.class));
        client=new PaystackClient(settings,builder,new MoneyMinorUnitConverter(),new ObjectMapper());
    }
    @ParameterizedTest @ValueSource(ints={400,401,429,500,503})
    void providerHttpErrorsNeverEscapeWithPayloadOrCause(int status){
        server.expect(requestTo("https://api.paystack.co/transaction/verify/RA-SAFE")).andRespond(withStatus(org.springframework.http.HttpStatus.valueOf(status)).body("UNTRUSTED_PROVIDER_BODY").contentType(MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client.verify("RA-SAFE")).isInstanceOf(CodedApiException.class).hasMessageNotContaining("UNTRUSTED").hasNoCause();server.verify();
    }
    @Test void timeoutIsSafeAndRetryable(){
        server.expect(anything()).andRespond(withException(new java.net.SocketTimeoutException("PRIVATE_PROVIDER_DETAIL")));
        assertThatThrownBy(()->client.verify("RA-SAFE")).isInstanceOf(CodedApiException.class).hasMessageNotContaining("PRIVATE").hasNoCause();server.verify();
    }
    @ParameterizedTest @ValueSource(strings={"live","","unknown"})
    void verificationRequiresConfiguredProviderDomain(String domain){
        server.expect(anything()).andRespond(withSuccess("{\"status\":true,\"data\":{\"domain\":\""+domain+"\",\"status\":\"success\",\"reference\":\"RA-SAFE\",\"amount\":5000,\"currency\":\"GHS\"}}",MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client.verify("RA-SAFE")).isInstanceOf(CodedApiException.class).hasMessageContaining("environment");server.verify();
    }
    @Test void actualWebhookHmacAcceptsExactBytesAndRejectsTampering() throws Exception {
        byte[] raw="{\"event\":\"charge.success\",\"data\":{\"reference\":\"RA-SAFE\"}}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var mac=Mac.getInstance("HmacSHA512");mac.init(new SecretKeySpec(settings.secretKey().getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA512"));
        String signature=HexFormat.of().formatHex(mac.doFinal(raw));var verifier=new PaystackWebhookVerifier(settings);
        assertThat(verifier.valid(raw,signature)).isTrue();assertThat(verifier.valid((new String(raw)+" ").getBytes(),signature)).isFalse();
        assertThat(verifier.valid(raw,null)).isFalse();assertThat(verifier.valid(raw,"invalid")).isFalse();
    }
    @ParameterizedTest @ValueSource(strings={"https://checkout.paystack.com.evil.test/fake","javascript:alert(1)","https://user@checkout.paystack.com/fake","https://checkout.paystack.com:8443/fake"})
    void initializationRejectsUntrustedCheckoutDestinations(String url){
        var attempt=attempt();server.expect(anything()).andRespond(withSuccess("{\"status\":true,\"data\":{\"reference\":\"RA-SAFE\",\"authorization_url\":\""+url+"\",\"access_code\":\"opaque\"}}",MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client.initialize(attempt,null)).isInstanceOf(CodedApiException.class);server.verify();
    }
    @Test void initializationChecksReferenceAndParsesRealProviderFields(){
        var attempt=attempt();server.expect(anything()).andRespond(withSuccess("{\"status\":true,\"data\":{\"reference\":\"RA-OTHER\",\"authorization_url\":\"https://checkout.paystack.com/safe\",\"access_code\":\"opaque\"}}",MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client.initialize(attempt,null)).isInstanceOf(CodedApiException.class);server.verify();
    }
    private PaymentAttempt attempt(){
        var user=new com.researchassistant.identity.entity.User();user.setEmail("fixture@example.test");var ws=new com.researchassistant.workspace.entity.Workspace();ws.setId(UUID.randomUUID());
        var intent=new BillingPaymentIntent();intent.setId(UUID.randomUUID());intent.setWorkspace(ws);intent.setInitiatedBy(user);intent.setPurchaseType(BillingPurchaseType.AI_CREDIT_PACK);
        var a=new PaymentAttempt();a.setId(UUID.randomUUID());a.setPaymentIntent(intent);a.setInternalReference("RA-SAFE");a.setExpectedAmount(new java.math.BigDecimal("20"));a.setCurrency("GHS");a.setAttemptNumber(1);return a;
    }
}
