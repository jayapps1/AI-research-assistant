package com.researchassistant.billing.admin;

import java.time.*;
import java.util.Map;

public record AdminBillingPeriod(OffsetDateTime from, OffsetDateTime to, String period) {
    public static AdminBillingPeriod resolve(Map<String,String> query, Clock clock) {
        var today=LocalDate.ofInstant(clock.instant(),ZoneOffset.UTC);
        var start=today.atStartOfDay().atOffset(ZoneOffset.UTC);
        var month=today.withDayOfMonth(1).atStartOfDay().atOffset(ZoneOffset.UTC);
        String period=query.getOrDefault("period","LAST_30_DAYS");
        var result=switch(period) {
            case "TODAY" -> new AdminBillingPeriod(start,start.plusDays(1),period);
            case "LAST_7_DAYS" -> new AdminBillingPeriod(start.minusDays(6),start.plusDays(1),period);
            case "LAST_30_DAYS" -> new AdminBillingPeriod(start.minusDays(29),start.plusDays(1),period);
            case "THIS_MONTH" -> new AdminBillingPeriod(month,month.plusMonths(1),period);
            case "PREVIOUS_MONTH" -> new AdminBillingPeriod(month.minusMonths(1),month,period);
            case "CUSTOM" -> custom(query,period);
            default -> throw new IllegalArgumentException("Select a supported reporting period.");
        };
        // Half-open UTC intervals prevent midnight payments appearing in two adjacent reports.
        if(!result.to.isAfter(result.from)||Duration.between(result.from,result.to).toDays()>366)
            throw new IllegalArgumentException("Select a positive reporting range of up to 366 days.");
        return result;
    }
    private static AdminBillingPeriod custom(Map<String,String> query,String period) {
        try{return new AdminBillingPeriod(OffsetDateTime.parse(query.getOrDefault("from","")),OffsetDateTime.parse(query.getOrDefault("to","")),period);}
        catch(DateTimeException ex){throw new IllegalArgumentException("Custom ranges require ISO timestamps with explicit offsets.");}
    }
}
