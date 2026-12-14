package com.researchassistant.billing;
import com.researchassistant.billing.admin.AdminBillingPeriod;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
class AdminBillingPeriodTest {
 @Test void reportingUsesUtcHalfOpenCalendarBoundaries(){var clock=Clock.fixed(Instant.parse("2035-03-01T00:30:00Z"),ZoneOffset.ofHours(-8));var today=AdminBillingPeriod.resolve(Map.of("period","TODAY"),clock);assertThat(today.from()).isEqualTo(OffsetDateTime.parse("2035-03-01T00:00:00Z"));assertThat(today.to()).isEqualTo(today.from().plusDays(1));var previous=AdminBillingPeriod.resolve(Map.of("period","PREVIOUS_MONTH"),clock);assertThat(previous.from()).isEqualTo(OffsetDateTime.parse("2035-02-01T00:00:00Z"));assertThat(previous.to()).isEqualTo(today.from());}
}
