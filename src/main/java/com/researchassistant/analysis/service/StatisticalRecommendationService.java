package com.researchassistant.analysis.service;

import com.researchassistant.dataset.model.DatasetVariable.MeasurementLevel;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.stereotype.Service;

/** Design-based advice only. Assumptions remain unverified until values are evaluated. */
@Service
public class StatisticalRecommendationService {
    public enum Intent { DESCRIBE, ASSOCIATION, COMPARE_GROUPS, PREDICT }
    public enum Method { DESCRIPTIVE, FREQUENCY, CHI_SQUARE, CORRELATION, T_TEST, PAIRED_T_TEST, ANOVA, REGRESSION }
    public record Design(@NotNull Intent intent, @NotEmpty List<@NotNull MeasurementLevel> measurementLevels,
                         @Positive Integer groupCount, boolean paired, @Positive Integer sampleSize,
                         @DecimalMin("0.0") @DecimalMax("1.0") Double missingFraction) {}
    public record Advice(Method recommendedMethod, String rationale, List<String> requiredVariables,
                         List<String> assumptions, List<String> warnings, List<String> blockingIssues,
                         List<String> alternativeMethods) {}

    public Advice recommend(Design d) {
        var warnings=new ArrayList<String>(); var blockers=new ArrayList<String>();
        var assumptions=new ArrayList<String>(); var required=new ArrayList<String>();
        if(d.sampleSize()==null)warnings.add("Sample size is unknown; adequacy has not been established.");
        else if(d.sampleSize()<3)blockers.add("At least three usable observations are needed for this recommendation workflow.");
        if(d.missingFraction()==null)warnings.add("Missingness has not been evaluated.");
        else if(d.missingFraction()>0)warnings.add("Specify and review a missing-data policy before execution.");
        var levels=d.measurementLevels()==null?List.<MeasurementLevel>of():d.measurementLevels();
        if(levels.isEmpty()||levels.contains(MeasurementLevel.UNKNOWN)||levels.contains(MeasurementLevel.TEXT))
            blockers.add("Select variables with known, supported measurement levels.");
        Method method=null; String reason="The supplied design does not identify a supported method.";
        boolean continuous=!levels.isEmpty()&&levels.stream().allMatch(StatisticalRecommendationService::continuous);
        if(d.intent()==Intent.DESCRIBE&&!levels.isEmpty()) {
            method=continuous?Method.DESCRIPTIVE:Method.FREQUENCY;reason="Summarize the selected measurement levels.";
            if(!continuous && levels.size()!=1) blockers.add("Frequency requires exactly one categorical variable; select variables separately.");
        } else if(d.intent()==Intent.ASSOCIATION&&levels.size()==2) {
            if(continuous) {method=Method.CORRELATION;reason="Association between two continuous variables.";assumptions.add("Evaluate linearity, outliers and independence; Pearson inference also requires distribution checks.");}
            else if(levels.stream().allMatch(StatisticalRecommendationService::categorical)) {method=Method.CHI_SQUARE;reason="Association between two categorical variables.";assumptions.add("Independent observations and expected contingency-cell frequencies must be evaluated.");}
        } else if(d.intent()==Intent.COMPARE_GROUPS) {
            if(d.paired()&&levels.size()==2&&continuous) {method=Method.PAIRED_T_TEST;reason="Two continuous measurements on paired observations.";assumptions.add("Verify pair identity and normality of within-pair differences.");}
            else if(!d.paired()&&levels.size()==2&&continuous(levels.getFirst())&&categorical(levels.get(1))&&d.groupCount()!=null&&d.groupCount()>=2) {
                method=d.groupCount()==2?Method.T_TEST:Method.ANOVA;reason="Continuous outcome compared across independent categorical groups.";
                assumptions.add("Verify independent observations, within-group residual distributions and variance homogeneity; consider Welch procedures.");
            }
        } else if(d.intent()==Intent.PREDICT&&levels.size()>=2&&continuous) {
            method=Method.REGRESSION;reason="Continuous outcome with explicitly ordered continuous predictors.";
            if(levels.size()!=2) blockers.add("Only simple linear regression with one predictor is implemented; multiple regression is deferred.");
            assumptions.add("Evaluate residual linearity, independence, variance, influential observations and multicollinearity.");
        }
        if(method==null)blockers.add("Review intent, variable roles, group count and pairing; no automatic fallback is applied.");
        if(!blockers.isEmpty())method=null;
        required.add("Variables must be selected from the project-owned dataset; outcome precedes grouping/predictor variables.");
        warnings.add("Recommendation is conditional advice. No assumption outcome or empirical result has been calculated.");
        return new Advice(method,reason,required,assumptions,warnings,blockers,List.of());
    }
    private static boolean continuous(MeasurementLevel l) {return l==MeasurementLevel.INTERVAL||l==MeasurementLevel.RATIO;}
    private static boolean categorical(MeasurementLevel l) {return l==MeasurementLevel.NOMINAL||l==MeasurementLevel.ORDINAL;}
}
