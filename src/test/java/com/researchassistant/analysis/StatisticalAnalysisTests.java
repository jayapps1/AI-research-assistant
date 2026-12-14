package com.researchassistant.analysis;
import com.researchassistant.analysis.service.StatisticalAnalysisService;
import com.researchassistant.analysis.service.StatisticalAnalysisService.Parameters;
import com.researchassistant.analysis.entity.AnalysisRun.AnalysisType;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class StatisticalAnalysisTests {
 final ObjectMapper json=new ObjectMapper();final StatisticalAnalysisService service=new StatisticalAnalysisService();
 final UUID a=UUID.randomUUID(),b=UUID.randomUUID();
 ObjectNode data(boolean categoricalA,boolean categoricalB,Object[][] rows){var s=json.createObjectNode();var vars=s.putArray("variables");for(int i=0;i<2;i++){boolean cat=i==0?categoricalA:categoricalB;vars.addObject().put("id",(i==0?a:b).toString()).put("variable_name",i==0?"a":"b").put("type",cat?"CATEGORY":"DECIMAL").put("measurement_level",cat?"NOMINAL":"RATIO");}var records=s.putArray("records");var values=s.putArray("values");for(var row:rows){String id=UUID.randomUUID().toString();records.addObject().put("id",id);for(int i=0;i<2;i++){var v=values.addObject().put("record_id",id).put("variable_id",(i==0?a:b).toString());if(row[i]==null)v.put("missing",true);else if(i==0?categoricalA:categoricalB)v.put("category_code",row[i].toString());else v.put("decimal_value",((Number)row[i]).doubleValue());}}return s;}
 Map<String,Object> run(AnalysisType m,ObjectNode s,boolean single,boolean paired){return service.calculate(m,s,new Parameters(single?List.of(a):List.of(a,b),"EXCLUDE_ANALYSIS_BY_ANALYSIS",.05,paired));}
 double number(Map<String,Object> m,String k){return ((Number)m.get(k)).doubleValue();}
 final Object[][] numeric={{1,2},{2,4},{3,5},{4,4},{5,5}};
 @Test void overflowIsRejectedInsteadOfPersistingNonFiniteStatistics(){
  assertThatThrownBy(()->run(AnalysisType.DESCRIPTIVE,data(false,false,new Object[][]{{1e308,1},{-1e308,2},{1e308,3}}),true,false)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Numeric range exceeded");
 }
 @Test void nullMissingPolicyIsValidationError(){
  assertThatThrownBy(()->service.calculate(AnalysisType.DESCRIPTIVE,data(false,false,numeric),new Parameters(List.of(a),null,.05,false))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("missing-data policy");
 }
 @Test void constantCorrelationAndEmptyNumericDataAreRejected(){
  assertThatThrownBy(()->run(AnalysisType.CORRELATION,data(false,false,new Object[][]{{1,2},{1,3},{1,4}}),false,false)).hasMessageContaining("vary");
  assertThatThrownBy(()->run(AnalysisType.DESCRIPTIVE,data(false,false,new Object[][]{}),true,false)).hasMessageContaining("No valid");
 }
 @Test void perfectCorrelationRemainsFinite(){
  var r=run(AnalysisType.CORRELATION,data(false,false,new Object[][]{{1,2},{2,4},{3,6}}),false,false);
  assertThat(number(r,"r")).isCloseTo(1,within(1e-12));assertThat(number(r,"pValue")).isEqualTo(0);
 }
 @Test void descriptive(){var r=run(AnalysisType.DESCRIPTIVE,data(false,false,numeric),true,false);var s=(Map<String,Object>)((List<?>)r.get("variables")).getFirst();assertThat(number(s,"mean")).isEqualTo(3);assertThat(number(s,"variance")).isEqualTo(2.5);assertThat(number(s,"median")).isEqualTo(3);}
 @Test void frequency(){var r=run(AnalysisType.FREQUENCY,data(true,true,new Object[][]{{"a","x"},{"a","y"},{"b","x"},{null,"y"}}),true,false);assertThat(number(r,"missingCount")).isEqualTo(1);assertThat((List<?>)r.get("categories")).hasSize(2);}
 ObjectNode table(){Object[][] rows=new Object[60][2];int k=0;for(int i=0;i<2;i++)for(int j=0;j<2;j++)for(int n=0;n<(i==j?20:10);n++)rows[k++]=new Object[]{"g"+i,"h"+j};return data(true,true,rows);}
 @Test void crosstab(){var r=run(AnalysisType.CROSSTAB,table(),false,false);assertThat((long[][])r.get("observed")).isDeepEqualTo(new long[][]{{20,10},{10,20}});assertThat(number(r,"grandTotal")).isEqualTo(60);}
 @Test void chiSquare(){var r=run(AnalysisType.CHI_SQUARE,table(),false,false);assertThat(number(r,"statistic")).isCloseTo(6.6666666667,within(1e-8));assertThat(number(r,"df")).isEqualTo(1);assertThat(number(r,"pValue")).isCloseTo(.0098232745,within(1e-8));}
 @Test void pearson(){var r=run(AnalysisType.CORRELATION,data(false,false,numeric),false,false);assertThat(number(r,"r")).isCloseTo(.7745966692,within(1e-8));assertThat(number(r,"pValue")).isCloseTo(.1240270627,within(1e-8));}
 @Test void welch(){var r=run(AnalysisType.T_TEST,data(false,true,new Object[][]{{1,"a"},{2,"a"},{3,"a"},{4,"b"},{5,"b"},{6,"b"}}),false,false);assertThat(number(r,"statistic")).isCloseTo(-3.674234614,within(1e-8));assertThat(number(r,"df")).isEqualTo(4);assertThat(number(r,"pValue")).isCloseTo(.0213116411,within(1e-8));}
 @Test void paired(){var r=run(AnalysisType.PAIRED_T_TEST,data(false,false,new Object[][]{{2,1},{4,2},{6,3},{8,4}}),false,true);assertThat(number(r,"meanDifference")).isEqualTo(2.5);assertThat(number(r,"statistic")).isCloseTo(3.8729833462,within(1e-8));assertThat(number(r,"df")).isEqualTo(3);}
 @Test void anova(){var r=run(AnalysisType.ONE_WAY_ANOVA,data(false,true,new Object[][]{{1,"a"},{2,"a"},{3,"a"},{4,"b"},{5,"b"},{6,"b"},{7,"c"},{8,"c"},{9,"c"}}),false,false);assertThat(number(r,"statistic")).isCloseTo(27,within(1e-9));assertThat(number(r,"pValue")).isCloseTo(.001,within(1e-10));assertThat(number(r,"betweenSumSquares")).isEqualTo(54);assertThat(number(r,"withinSumSquares")).isEqualTo(6);}
 @Test void regression(){var r=run(AnalysisType.LINEAR_REGRESSION,data(false,false,numeric),false,false);assertThat(number(r,"rSquared")).isCloseTo(.6,within(1e-9));assertThat(number(r,"intercept")).isCloseTo(-1,within(1e-8));}
 @Test void rejectUnpaired(){assertThatThrownBy(()->run(AnalysisType.PAIRED_T_TEST,data(false,false,numeric),false,false)).hasMessageContaining("pairing");}
 @Test void rejectCategoricalPearson(){assertThatThrownBy(()->run(AnalysisType.CORRELATION,table(),false,false)).hasMessageContaining("continuous");}
 @Test void rejectUnsupportedMissingPolicy(){assertThatThrownBy(()->service.calculate(AnalysisType.DESCRIPTIVE,data(false,false,numeric),new Parameters(List.of(a),"IMPUTE_ZERO",.05,false))).hasMessageContaining("missing-data policy");}
 @Test void missingValuesAreExcludedWithoutZeroImputation(){
  var s=data(false,false,new Object[][]{{1,2},{3,null},{null,4}});
  var available=run(AnalysisType.DESCRIPTIVE,s,true,false);
  var summary=(Map<String,Object>)((List<?>)available.get("variables")).getFirst();
  assertThat(number(summary,"mean")).isEqualTo(2);assertThat(number(summary,"missingCount")).isEqualTo(1);
  var listwise=service.calculate(AnalysisType.DESCRIPTIVE,s,new Parameters(List.of(a,b),"LISTWISE_DELETE",.05,false));
  var first=(Map<String,Object>)((List<?>)listwise.get("variables")).getFirst();
  assertThat(number(first,"validCount")).isEqualTo(1);assertThat(number(first,"excludedCount")).isEqualTo(2);
 }
 @Test void expectedCellAssumptionIsActuallyEvaluated(){
  var result=run(AnalysisType.CHI_SQUARE,data(true,true,new Object[][]{{"a","x"},{"a","y"},{"b","x"},{"b","y"}}),false,false);
  assertThat(number(result,"expectedCellsBelowFive")).isEqualTo(4);
  assertThat((Map<String,String>)result.get("assumptions")).containsEntry("expectedCellFrequencies","FAILED").containsEntry("normality","NOT_EVALUATED");
 }
 @Test void invalidNumericStringsAreRejected(){
  var s=data(false,false,numeric);((ObjectNode)s.path("values").get(0)).put("decimal_value","bad");
  assertThatThrownBy(()->run(AnalysisType.DESCRIPTIVE,s,true,false)).hasMessageContaining("Invalid numeric value");
 }
 @Test void multipleRegressionIsExplicitlyRejected(){
  assertThatThrownBy(()->service.calculate(AnalysisType.LINEAR_REGRESSION,data(false,false,numeric),new Parameters(List.of(a),"LISTWISE_DELETE",.05,false))).hasMessageContaining("multiple regression");
 }
}
