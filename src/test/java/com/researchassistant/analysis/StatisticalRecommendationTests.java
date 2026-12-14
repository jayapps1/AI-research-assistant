package com.researchassistant.analysis;
import com.researchassistant.analysis.service.StatisticalRecommendationService;
import com.researchassistant.dataset.model.DatasetVariable.MeasurementLevel;
import org.junit.jupiter.api.Test;
import java.util.*;
import static com.researchassistant.analysis.service.StatisticalRecommendationService.*;
import static org.assertj.core.api.Assertions.*;

class StatisticalRecommendationTests {
    private final StatisticalRecommendationService service=new StatisticalRecommendationService();
    Advice advice(Intent intent,boolean paired,Integer groups,MeasurementLevel... levels) {
        return service.recommend(new Design(intent,List.of(levels),groups,paired,30,0.0));
    }
    @Test void associationsRespectMeasurementLevels() {
        assertThat(advice(Intent.ASSOCIATION,false,null,MeasurementLevel.NOMINAL,MeasurementLevel.ORDINAL).recommendedMethod()).isEqualTo(Method.CHI_SQUARE);
        assertThat(advice(Intent.ASSOCIATION,false,null,MeasurementLevel.RATIO,MeasurementLevel.INTERVAL).recommendedMethod()).isEqualTo(Method.CORRELATION);
    }
    @Test void groupingAndPairingDetermineComparison() {
        assertThat(advice(Intent.COMPARE_GROUPS,false,2,MeasurementLevel.RATIO,MeasurementLevel.NOMINAL).recommendedMethod()).isEqualTo(Method.T_TEST);
        assertThat(advice(Intent.COMPARE_GROUPS,false,3,MeasurementLevel.RATIO,MeasurementLevel.NOMINAL).recommendedMethod()).isEqualTo(Method.ANOVA);
        assertThat(advice(Intent.COMPARE_GROUPS,true,null,MeasurementLevel.RATIO,MeasurementLevel.RATIO).recommendedMethod()).isEqualTo(Method.PAIRED_T_TEST);
    }
    @Test void predictionAndUnsupportedDesignsNeverFallbackSilently() {
        assertThat(advice(Intent.PREDICT,false,null,MeasurementLevel.RATIO,MeasurementLevel.RATIO).recommendedMethod()).isEqualTo(Method.REGRESSION);
        assertThat(advice(Intent.PREDICT,false,null,MeasurementLevel.RATIO,MeasurementLevel.RATIO,MeasurementLevel.INTERVAL).recommendedMethod()).isNull();
        assertThat(advice(Intent.COMPARE_GROUPS,false,null,MeasurementLevel.RATIO,MeasurementLevel.NOMINAL).blockingIssues()).isNotEmpty();
        assertThat(advice(Intent.ASSOCIATION,false,null,MeasurementLevel.TEXT,MeasurementLevel.RATIO).recommendedMethod()).isNull();
        assertThat(advice(Intent.ASSOCIATION,false,null).recommendedMethod()).isNull();
        assertThat(service.recommend(new Design(Intent.DESCRIBE,List.of(MeasurementLevel.RATIO),null,false,null,null)).warnings()).anyMatch(w->w.contains("Sample size is unknown"));
    }
}
