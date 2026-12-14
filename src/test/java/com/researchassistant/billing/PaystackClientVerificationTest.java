package com.researchassistant.billing;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class PaystackClientVerificationTest {
 @Test void realHttpResponseMetadataRemainsReadableWithBootJacksonThreeConverter(){
  var settings=new PaymentProperties(true,PaymentEnvironment.TEST,"sk_test_"+java.util.UUID.randomUUID(),null,"http://127.0.0.1",false,null,null,5,null,null,null);
  var builder=spy(RestClient.builder());var server=MockRestServiceServer.bindTo(builder).build();
  // Keep all HTTP requests in the mock transport while retaining the real message converters.
  doReturn(builder).when(builder).requestFactory(isA(SimpleClientHttpRequestFactory.class));
  var client=new PaystackClient(settings,builder,new MoneyMinorUnitConverter(),new ObjectMapper());
  server.expect(requestTo("https://api.paystack.co/transaction/verify/RA-FIXTURE")).andRespond(withSuccess("""
   {"status":true,"message":"Verified","extra_response_field":true,"data":{"domain":"test","status":"success","reference":"RA-FIXTURE","amount":4000,"currency":"GHS","metadata":{"workspaceId":"fixture-workspace","internalPaymentIntentId":"fixture-intent"},"additional_provider_field":"ignored"}}
   """,MediaType.APPLICATION_JSON));
  var response=client.verify("RA-FIXTURE");assertThat(response.status()).isTrue();assertThat(response.data().amount()).isEqualTo(4000L);assertThat(response.data().metadata().path("workspaceId").asText()).isEqualTo("fixture-workspace");server.verify();
 }
 @Test void malformedVerificationFailsClosedWithoutEchoingProviderPayload(){
  var settings=new PaymentProperties(true,PaymentEnvironment.TEST,"sk_test_"+java.util.UUID.randomUUID(),null,"http://127.0.0.1",false,null,null,5,null,null,null);
  var builder=spy(RestClient.builder());var server=MockRestServiceServer.bindTo(builder).build();doReturn(builder).when(builder).requestFactory(isA(SimpleClientHttpRequestFactory.class));var client=new PaystackClient(settings,builder,new MoneyMinorUnitConverter(),new ObjectMapper());
  server.expect(requestTo("https://api.paystack.co/transaction/verify/RA-BAD")).andRespond(withSuccess("not valid json",MediaType.APPLICATION_JSON));
  assertThatThrownBy(()->client.verify("RA-BAD")).isInstanceOf(com.researchassistant.common.error.CodedApiException.class).hasMessageNotContaining("not valid json");server.verify();
 }
}
