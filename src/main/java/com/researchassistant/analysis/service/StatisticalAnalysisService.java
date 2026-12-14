package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.*;
import com.researchassistant.analysis.entity.AnalysisRun.AnalysisType;
import org.apache.commons.math3.stat.descriptive.DescriptiveStatistics;
import org.apache.commons.math3.stat.inference.ChiSquareTest;
import org.apache.commons.math3.stat.correlation.PearsonsCorrelation;
import org.apache.commons.math3.stat.regression.SimpleRegression;
import org.apache.commons.math3.distribution.*;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class StatisticalAnalysisService {
 public record Parameters(List<UUID> variableIds, String missingDataPolicy, double alpha, boolean paired) {}
 public Map<String,Object> calculate(AnalysisType method, JsonNode snapshot, Parameters p) {
  var result=calculateInternal(method,snapshot,p);
  requireFinite(result);
  return result;
 }
 private static void requireFinite(Object value) {
  if(value instanceof Number number) require(Double.isFinite(number.doubleValue()),"Numeric range exceeded; rescale measurements before analysis");
  else if(value instanceof Map<?,?> map) map.values().forEach(StatisticalAnalysisService::requireFinite);
  else if(value instanceof Iterable<?> items) items.forEach(StatisticalAnalysisService::requireFinite);
  else if(value!=null && value.getClass().isArray()) for(int i=0;i<java.lang.reflect.Array.getLength(value);i++) requireFinite(java.lang.reflect.Array.get(value,i));
 }
 private Map<String,Object> calculateInternal(AnalysisType method, JsonNode snapshot, Parameters p) {
  require(p!=null && p.variableIds()!=null && !p.variableIds().isEmpty(),"Select variables");
  require(p.alpha()>0 && p.alpha()<1,"Alpha must be between zero and one");
  require(p.missingDataPolicy()!=null && Set.of("EXCLUDE_ANALYSIS_BY_ANALYSIS","LISTWISE_DELETE","PAIRWISE_DELETE").contains(p.missingDataPolicy()),"Unsupported missing-data policy; only complete selected rows are used");
  require(new HashSet<>(p.variableIds()).size()==p.variableIds().size(),"Select distinct variables");
  List<JsonNode> vars=new ArrayList<>();
  for(UUID id:p.variableIds()) {JsonNode found=null;for(var v:snapshot.path("variables"))if(v.path("id").asText().equals(id.toString()))found=v;require(found!=null,"Variable not in revision");vars.add(found);}
  Map<String,JsonNode> values=new HashMap<>();for(var v:snapshot.path("values"))values.put(v.path("record_id").asText()+":"+v.path("variable_id").asText(),v);
  List<List<Object>> rows=new ArrayList<>();
  for(var r:snapshot.path("records")) {List<Object> row=new ArrayList<>();for(var v:vars)row.add(value(values.get(r.path("id").asText()+":"+v.path("id").asText()),v));rows.add(row);}
  int total=rows.size();var complete=rows.stream().filter(r->r.stream().noneMatch(Objects::isNull)).toList();
  Map<String,Object> out=new LinkedHashMap<>();List<String>warnings=new ArrayList<>();
  out.put("method",method.name());out.put("alpha",p.alpha());out.put("missingDataPolicy",p.missingDataPolicy());out.put("warnings",warnings);
  Map<String,String> assumptions=new LinkedHashMap<>(Map.of("independence","NOT_EVALUATED","normality","NOT_EVALUATED","linearity","NOT_EVALUATED","equalVariance","NOT_EVALUATED"));out.put("assumptions",assumptions);
  warnings.add("Independence and distribution assumptions have not been evaluated. Review study design and diagnostics.");
  if(method==AnalysisType.DESCRIPTIVE||method==AnalysisType.DESCRIPTIVE_SUMMARY) {
   vars.forEach(StatisticalAnalysisService::numeric);List<Object> summaries=new ArrayList<>();
   for(int j=0;j<vars.size();j++){final int k=j;var source="LISTWISE_DELETE".equals(p.missingDataPolicy())?complete:rows;double[] x=source.stream().map(r->r.get(k)).filter(Objects::nonNull).mapToDouble(v->(Double)v).toArray();var summary=summary(x);summary.put("variableId",p.variableIds().get(j));summary.put("count",total);summary.put("excludedCount",total-x.length);summary.put("missingCount",rows.stream().filter(r->r.get(k)==null).count());summaries.add(summary);}out.put("variables",summaries);return out;
  }
  if(method==AnalysisType.FREQUENCY) {
   require(vars.size()==1,"Frequency requires one variable");categorical(vars.getFirst());Map<Object,Long> counts=new TreeMap<>();for(var r:rows)if(r.getFirst()!=null)counts.merge(r.getFirst(),1L,Long::sum);long valid=counts.values().stream().mapToLong(Long::longValue).sum();out.put("total",total);out.put("missingCount",total-valid);out.put("categories",counts.entrySet().stream().map(e->Map.of("category",e.getKey(),"frequency",e.getValue(),"percentage",100.0*e.getValue()/total,"validPercentage",100.0*e.getValue()/valid)).toList());return out;
  }
  require(vars.size()==2,"This method requires exactly two variables; multiple regression is not implemented");
  require(!complete.isEmpty(),"No complete observations");out.put("n",complete.size());out.put("missingCount",total-complete.size());
  if(method==AnalysisType.CROSSTAB||method==AnalysisType.CHI_SQUARE) {
   vars.forEach(StatisticalAnalysisService::categorical);var a=complete.stream().map(r->r.get(0).toString()).distinct().sorted().toList();var b=complete.stream().map(r->r.get(1).toString()).distinct().sorted().toList();long[][] cells=new long[a.size()][b.size()];long[] rt=new long[a.size()],ct=new long[b.size()];for(var r:complete){int i=a.indexOf(r.get(0).toString()),j=b.indexOf(r.get(1).toString());cells[i][j]++;rt[i]++;ct[j]++;}out.put("rowCategories",a);out.put("columnCategories",b);out.put("observed",cells);out.put("rowTotals",rt);out.put("columnTotals",ct);out.put("grandTotal",complete.size());double[][] expected=new double[a.size()][b.size()],rp=new double[a.size()][b.size()];int small=0;for(int i=0;i<a.size();i++)for(int j=0;j<b.size();j++){expected[i][j]=(double)rt[i]*ct[j]/complete.size();rp[i][j]=100.0*cells[i][j]/rt[i];if(expected[i][j]<5)small++;}out.put("rowPercentages",rp);
   if(method==AnalysisType.CHI_SQUARE){require(a.size()>1&&b.size()>1,"Chi-square requires at least two observed categories per variable");var test=new ChiSquareTest();out.put("expected",expected);out.put("statistic",test.chiSquare(cells));out.put("df",(a.size()-1)*(b.size()-1));inference(out,test.chiSquareTest(cells),p.alpha());out.put("expectedCellsBelowFive",small);assumptions.put("expectedCellFrequencies",small==0?"PASSED":"FAILED");if(small>0)warnings.add(small+" expected cells below 5; asymptotic inference may be unreliable.");}return out;
  }
  numeric(vars.getFirst());double[] y=complete.stream().mapToDouble(r->(Double)r.get(0)).toArray();
  if(method==AnalysisType.T_TEST||method==AnalysisType.ANOVA||method==AnalysisType.ONE_WAY_ANOVA) {
   categorical(vars.get(1));Map<String,List<Double>> groups=new TreeMap<>();for(var r:complete)groups.computeIfAbsent(r.get(1).toString(),k->new ArrayList<>()).add((Double)r.getFirst());require(groups.size()>=2,"At least two groups required");var arrays=groups.values().stream().map(l->l.stream().mapToDouble(Double::doubleValue).toArray()).toList();for(var x:arrays)require(x.length>=2,"Each group requires at least two complete observations");out.put("groups",groups.entrySet().stream().map(e->{var s=summary(e.getValue().stream().mapToDouble(Double::doubleValue).toArray());s.put("category",e.getKey());return s;}).toList());
   if(method==AnalysisType.T_TEST){require(groups.size()==2,"Independent t-test requires exactly two groups");var a=new DescriptiveStatistics(arrays.get(0));var b=new DescriptiveStatistics(arrays.get(1));double va=a.getVariance()/a.getN(),vb=b.getVariance()/b.getN(),se=Math.sqrt(va+vb);require(se>0,"Zero standard error");double df=Math.pow(va+vb,2)/(va*va/(a.getN()-1)+vb*vb/(b.getN()-1));out.put("procedure","Welch independent-samples t-test");tResult(out,a.getMean()-b.getMean(),se,df,p.alpha());return out;}
   double mean=new DescriptiveStatistics(y).getMean(),ssb=0,ssw=0;for(var x:arrays){var s=new DescriptiveStatistics(x);ssb+=x.length*Math.pow(s.getMean()-mean,2);for(double v:x)ssw+=Math.pow(v-s.getMean(),2);}double dfb=groups.size()-1,dfw=y.length-groups.size();require(ssw>0,"Zero within-group variance");double f=(ssb/dfb)/(ssw/dfw);out.put("betweenSumSquares",ssb);out.put("withinSumSquares",ssw);out.put("betweenDf",dfb);out.put("withinDf",dfw);out.put("betweenMeanSquare",ssb/dfb);out.put("withinMeanSquare",ssw/dfw);out.put("statistic",f);inference(out,new FDistribution(dfw,dfb).cumulativeProbability(1/f),p.alpha());warnings.add("No post-hoc comparisons calculated.");return out;
  }
  numeric(vars.get(1));require(complete.size()>=3,"At least three complete observations required");double[] x=complete.stream().mapToDouble(r->(Double)r.get(1)).toArray();
  if(method==AnalysisType.PAIRED_T_TEST){require(p.paired(),"Explicit same-record pairing is required");double[] d=new double[y.length];for(int i=0;i<y.length;i++)d[i]=y[i]-x[i];var s=new DescriptiveStatistics(d);require(s.getStandardDeviation()>0,"Zero variance of paired differences");out.put("pairCount",d.length);out.put("differenceSD",s.getStandardDeviation());tResult(out,s.getMean(),s.getStandardDeviation()/Math.sqrt(d.length),d.length-1,p.alpha());return out;}
  require(new DescriptiveStatistics(x).getVariance()>0 && new DescriptiveStatistics(y).getVariance()>0,"Variables must vary");
  if(method==AnalysisType.CORRELATION){double r=new PearsonsCorrelation().correlation(x,y);out.put("r",r);out.put("df",x.length-2);inference(out,Math.abs(r)>=1?0:2*new TDistribution(x.length-2).cumulativeProbability(-Math.abs(r*Math.sqrt((x.length-2)/(1-r*r)))),p.alpha());return out;}
  if(method==AnalysisType.LINEAR_REGRESSION||method==AnalysisType.REGRESSION){var reg=new SimpleRegression(true);for(int i=0;i<x.length;i++)reg.addData(x[i],y[i]);require(reg.getMeanSquareError()>0,"Perfect fit has no residual variance for coefficient inference");double df=x.length-2;var td=new TDistribution(df);out.put("rSquared",reg.getRSquare());out.put("adjustedRSquared",1-(1-reg.getRSquare())*(x.length-1)/df);out.put("intercept",reg.getIntercept());out.put("coefficients",List.of(coefficient("intercept",reg.getIntercept(),reg.getInterceptStdErr(),td),coefficient(vars.get(1).path("variable_name").asText(),reg.getSlope(),reg.getSlopeStdErr(),td)));out.put("df",df);out.put("modelStatistic",Math.pow(reg.getSlope()/reg.getSlopeStdErr(),2));inference(out,reg.getSignificance(),p.alpha());warnings.add("Simple OLS regression only; multiple predictors are deferred.");return out;}
  throw new IllegalArgumentException("Method is not executable: "+method);
 }
 private static Map<String,Object> coefficient(String name,double b,double se,TDistribution t){return Map.of("name",name,"estimate",b,"standardError",se,"statistic",b/se,"pValue",2*t.cumulativeProbability(-Math.abs(b/se)));}
 private static void tResult(Map<String,Object> out,double diff,double se,double df,double alpha){double t=diff/se,margin=new TDistribution(df).inverseCumulativeProbability(1-alpha/2)*se;out.put("meanDifference",diff);out.put("standardError",se);out.put("statistic",t);out.put("df",df);out.put("confidenceInterval",List.of(diff-margin,diff+margin));inference(out,2*new TDistribution(df).cumulativeProbability(-Math.abs(t)),alpha);}
 private static void inference(Map<String,Object> out,double p,double alpha){require(Double.isFinite(p),"Inference is undefined for these data");out.put("pValue",p);out.put("significant",p<alpha);}
 static Map<String,Object> summary(double[] x){require(x.length>0,"No valid numeric observations");var s=new DescriptiveStatistics(x);Map<String,Object> m=new LinkedHashMap<>();m.put("validCount",x.length);m.put("mean",s.getMean());m.put("median",s.getPercentile(50));m.put("minimum",s.getMin());m.put("maximum",s.getMax());m.put("variance",x.length>1?s.getVariance():null);m.put("standardDeviation",x.length>1?s.getStandardDeviation():null);m.put("q1",s.getPercentile(25));m.put("q3",s.getPercentile(75));m.put("iqr",s.getPercentile(75)-s.getPercentile(25));return m;}
 static void numeric(JsonNode v){require(Set.of("INTERVAL","RATIO").contains(v.path("measurement_level").asText())&&Set.of("INTEGER","DECIMAL").contains(v.path("type").asText()),"Numeric analysis requires stored continuous numeric metadata");}
 static void categorical(JsonNode v){require(Set.of("NOMINAL","ORDINAL").contains(v.path("measurement_level").asText()),"Categorical analysis requires nominal/ordinal metadata");}
 static Object value(JsonNode v,JsonNode variable){if(v==null||v.path("missing").asBoolean())return null;String type=variable.path("type").asText();String field=switch(type){case "INTEGER"->"integer_value";case "DECIMAL"->"decimal_value";case "CATEGORY","ORDINAL"->"category_code";case "BOOLEAN"->"boolean_value";default->"string_value";};JsonNode n=v.path(field);if(n.isNull()||n.isMissingNode()||n.asText().isBlank()||n.asText().equals(variable.path("missing_value_code").asText("\u0000")))return null;if(type.equals("INTEGER")||type.equals("DECIMAL")){require(n.isNumber()&&Double.isFinite(n.asDouble()),"Invalid numeric value");return n.asDouble();}return n.asText();}
 static void require(boolean ok,String message){if(!ok)throw new IllegalArgumentException(message);}
}
