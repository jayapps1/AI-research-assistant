package com.researchassistant.academic.quality;

import java.util.*;

/** Coverage is bounded to reviewed sources. Confidence never licenses a universal absence claim. */
public final class GapConfidencePolicy {
    private GapConfidencePolicy() {}
    public record Assessment(String level,String reason,List<String> missingEvidence) {}
    public static Assessment assess(long sources,long citationReadySources,long comparableSources,boolean requiresSystemComparison,boolean verifiedSystemEvidence) {
        var missing=new ArrayList<String>();
        if(sources<3)missing.add("More relevant comparable studies");
        if(citationReadySources<sources)missing.add("Bibliographic/source-quality review");
        if(comparableSources<2)missing.add("Evidence directly comparable to the project context and approach");
        if(requiresSystemComparison&&!verifiedSystemEvidence)missing.add("Verified documentation/evaluation of comparable systems");
        String level=sources<3||citationReadySources==0||comparableSources==0||requiresSystemComparison&&!verifiedSystemEvidence?"LOW":sources>=8&&citationReadySources>=6&&comparableSources>=3?"HIGH":"MODERATE";
        String reason=(level.equals("LOW")?"Limited source coverage/quality. ":level.equals("HIGH")?"Strong coverage among the reviewed, comparable sources. ":"Multiple relevant sources support a provisional synthesis. ")
                +"This is not a systematic search and not proof of universal absence or an exhaustive search."+(missing.isEmpty()?" Review local/contextual applicability before accepting.":" Missing/review needed: "+String.join("; ",missing)+".");
        return new Assessment(level,reason,List.copyOf(missing));
    }
}
