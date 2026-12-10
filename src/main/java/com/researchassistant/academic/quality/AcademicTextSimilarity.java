package com.researchassistant.academic.quality;

import org.springframework.stereotype.Component;
import java.util.*;

/** Local concept-normalized vectors: advisory similarity, no provider calls or generation credits. */
@Component
public class AcademicTextSimilarity {
    private static final Set<String> STOP=Set.of("a","an","the","of","to","in","on","for","and","or","with","by","from","as","is","are","was","were","be","been","being","this","that","these","those","it","its","will","would","should","can","could","may","how","what","which","why","when","where","does","do","did","has","have","had","our","we","their","there","than","into","through","between","using","used","use","study","research","project","proposed","aim","objective","question");
    private static final Map<String,String> CONCEPTS=Map.ofEntries(
        Map.entry("assess","evaluate"),Map.entry("assessment","evaluate"),Map.entry("evaluation","evaluate"),Map.entry("evaluating","evaluate"),
        Map.entry("analyse","analyze"),Map.entry("analysis","analyze"),Map.entry("examine","analyze"),Map.entry("investigate","analyze"),
        Map.entry("identify","determine"),Map.entry("identification","determine"),Map.entry("establish","determine"),
        Map.entry("influence","affect"),Map.entry("influencing","affect"),Map.entry("impact","affect"),Map.entry("effect","affect"),
        Map.entry("performance","perform"),Map.entry("structural","structure"),Map.entry("utilize","use"),Map.entry("utilise","use"),
        Map.entry("increase","improve"),Map.entry("enhance","improve"),Map.entry("decrease","reduce"),Map.entry("diminish","reduce"),
        Map.entry("barrier","obstacle"),Map.entry("challenge","obstacle"),Map.entry("limitation","constraint"),
        Map.entry("requirement","criterion"),Map.entry("criteria","criterion"),Map.entry("benefit","advantage"));
    public Set<String> concepts(String text) {
        var result=new HashSet<String>();
        if(text==null)return result;
        String normalized=text.replaceAll("\\[\\[citation:[^]]+]]|\\[E\\d+]", " ").toLowerCase(Locale.ROOT);
        for(String token:normalized.split("[^\\p{L}\\p{N}]+"))if(!token.isBlank()&&!STOP.contains(token)) {
            String term=CONCEPTS.getOrDefault(token,token);
            if(term.endsWith("ies")&&term.length()>5)term=term.substring(0,term.length()-3)+"y";
            else if(term.endsWith("ing")&&term.length()>6)term=term.substring(0,term.length()-3);
            else if(term.endsWith("ed")&&term.length()>5)term=term.substring(0,term.length()-2);
            else if(term.endsWith("s")&&!term.endsWith("ss")&&term.length()>3)term=term.substring(0,term.length()-1);
            result.add(CONCEPTS.getOrDefault(term,term));
        }
        return result;
    }
    public double score(String a,String b) {
        var left=concepts(a);var right=concepts(b);if(left.isEmpty()||right.isEmpty())return 0;
        var shared=new HashSet<>(left);shared.retainAll(right);
        return shared.size()/Math.sqrt((double)left.size()*right.size());
    }
    public double alignment(String objective,String question) {
        var left=concepts(objective);var right=concepts(question);
        for(String action:List.of("evaluate","analyze","determine","design","develop","implement","describe","compare","explore")){left.remove(action);right.remove(action);}
        if(left.isEmpty()||right.isEmpty())return 0;
        var shared=new HashSet<>(left);shared.retainAll(right);
        return shared.size()/(double)Math.min(left.size(),right.size());
    }
    public boolean repeated(String a,String b) {
        if(a==null||b==null||a.split("\\s+").length<35||b.split("\\s+").length<35)return false;
        return facts(a).equals(facts(b))&&score(a,b)>=.86;
    }
    public Set<String> facts(String text) {
        var result=new HashSet<String>();var words=Objects.toString(text,"").toLowerCase(Locale.ROOT).split("[^a-z0-9.]+");
        for(String word:words)if(word.matches(".*\\d.*")||Set.of("not","no","never","without","planned","implemented","verified","unknown").contains(word))result.add(word);
        return result;
    }
}
