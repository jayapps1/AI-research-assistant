package com.researchassistant.common.web;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import java.nio.file.*;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class ProductionDefaultsSecurityTests {
    @SuppressWarnings("unchecked")
    private Object at(Map<String,Object> root,String... path) {
        Object value=root;
        for(String key:path)value=((Map<String,Object>)value).get(key);
        return value;
    }
    @Test void sensitiveDefaultsCannotBootstrapKnownCredentialsOrUseApplicationDatabaseForTests() throws Exception {
        Map<String,Object> main=new Yaml().load(Files.readString(Path.of("src/main/resources/application.yaml")));
        assertThat(at(main,"app","seed","super-admin","enabled")).isEqualTo("${SUPERADMIN_SEED_ENABLED:false}");
        assertThat(at(main,"app","seed","super-admin","password")).isEqualTo("${SUPERADMIN_PASSWORD:}");
        assertThat(at(main,"app","security","jwt","secret")).isEqualTo("${JWT_SECRET}");
        assertThat(at(main,"app","security","credentials","encryption-key")).isEqualTo("${CREDENTIAL_ENCRYPTION_KEY}");
        assertThat(at(main,"app","rate-limit","enabled")).isEqualTo("${RATE_LIMIT_ENABLED:true}");
        Map<String,Object> test=new Yaml().load(Files.readString(Path.of("src/test/resources/application.yaml")));
        assertThat(at(test,"spring","datasource","url").toString()).contains("research_assistant_test").doesNotContain("/research_assist}");
        assertThat(at(test,"spring","datasource","password")).isEqualTo("${TEST_DATABASE_PASSWORD:}");
        assertThat(at(test,"spring","jpa","hibernate","ddl-auto")).isEqualTo("validate");
    }
}
