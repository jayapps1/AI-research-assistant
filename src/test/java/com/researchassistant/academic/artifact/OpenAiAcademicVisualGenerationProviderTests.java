package com.researchassistant.academic.artifact;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.ai.config.AiProperties;
import com.researchassistant.ai.provider.AiProviderType;
import com.researchassistant.evidence.service.VisualReferenceException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.RestClient;
import org.springframework.transaction.PlatformTransactionManager;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OpenAiAcademicVisualGenerationProviderTests {
    private HttpServer server;
    private final MockEnvironment env=new MockEnvironment().withProperty("OPENAI_API_KEY","test-key");
    private OpenAiAcademicVisualGenerationProvider provider(AiProviderType type) {
        var properties=new AiProperties(new AiProperties.Generation(true,type,"test-model",0,100,Duration.ofSeconds(5)),null,null,null,null,null);
        return new OpenAiAcademicVisualGenerationProvider(env,properties,null,null,null,null,mock(PlatformTransactionManager.class),RestClient.builder(),new ObjectMapper());
    }
    @AfterEach void close(){if(server!=null)server.stop(0);}
    private void respond(int status,String body,AtomicReference<String> request) throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/images/generations",exchange->{
            request.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json");
            exchange.getResponseHeaders().add("x-request-id","image-request-1");
            exchange.sendResponseHeaders(status,bytes.length);
            try(var out=exchange.getResponseBody()){out.write(bytes);}
        });
        server.start();env.withProperty("spring.ai.openai.base-url","http://127.0.0.1:"+server.getAddress().getPort());
    }
    @Test void requiresEnabledOpenAiProviderAndAcceptsEnvironmentKeyFallback() {
        env.withProperty("spring.ai.openai.api-key","");
        assertThat(provider(AiProviderType.OPENAI).available()).isTrue();
        assertThat(provider(AiProviderType.NONE).available()).isFalse();
        env.withProperty("app.ai.artifacts.images.enabled","false");
        assertThat(provider(AiProviderType.OPENAI).available()).isFalse();
    }
    @Test void sendsImageRequestAndPreservesModalityUsage() throws Exception {
        var request=new AtomicReference<String>();
        respond(200,"{\"data\":[{\"b64_json\":\"AQID\"}],\"usage\":{\"input_tokens\":15,\"input_tokens_details\":{\"image_tokens\":5},\"output_tokens\":20}}",request);
        var response=provider(AiProviderType.OPENAI).call("configured-image-model","Project illustration");
        assertThat(response.png()).containsExactly(1,2,3);
        assertThat(response.textInputTokens()).isEqualTo(10);
        assertThat(response.imageInputTokens()).isEqualTo(5);
        assertThat(response.outputTokens()).isEqualTo(20);
        assertThat(response.providerRequestId()).isEqualTo("image-request-1");
        var body=new ObjectMapper().readTree(request.get());
        assertThat(body.path("model").asText()).isEqualTo("configured-image-model");
        assertThat(body.path("n").asInt()).isEqualTo(1);
        assertThat(body.path("output_format").asText()).isEqualTo("png");
    }
    @Test void missingUsageCannotBecomeAnEstimatedUserCharge() throws Exception {
        respond(200,"{\"data\":[{\"b64_json\":\"AQID\"}]}",new AtomicReference<>());
        assertThatThrownBy(()->provider(AiProviderType.OPENAI).call("model","prompt"))
            .isInstanceOfSatisfying(VisualReferenceException.class,e->assertThat(e.getCode()).isEqualTo("IMAGE_USAGE_UNAVAILABLE"));
    }
    @Test void authenticationFailureHasActionableCodeAndNoProviderBodyLeak() throws Exception {
        respond(401,"{\"error\":\"sensitive-provider-detail\"}",new AtomicReference<>());
        assertThatThrownBy(()->provider(AiProviderType.OPENAI).call("model","prompt"))
            .isInstanceOfSatisfying(VisualReferenceException.class,e->{
                assertThat(e.getCode()).isEqualTo("IMAGE_PROVIDER_AUTHENTICATION_FAILED");
                assertThat(e.getMessage()).doesNotContain("sensitive-provider-detail","test-key");
            });
    }
}
