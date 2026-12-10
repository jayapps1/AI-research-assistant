package com.researchassistant.academic.quality;

import com.fasterxml.jackson.databind.*;
import java.util.*;

/** Prose references must resolve to actual canonical artifacts, not to a promise in generated text. */
public final class AcademicArtifactChecks {
    public static Set<UUID> placedEvidence(String contentJson){var ids=new HashSet<UUID>();try{placed(new ObjectMapper().readTree(Objects.toString(contentJson,"{}")),ids);}catch(Exception ignored){}return ids;}
    private static void placed(JsonNode node,Set<UUID> ids){if(node==null)return;if(Set.of("figure","image","chart","table").contains(node.path("type").asText()))try{ids.add(UUID.fromString(node.path("attrs").path("evidenceId").asText(node.path("attrs").path("figureId").asText())));}catch(IllegalArgumentException ignored){}node.path("content").forEach(child->placed(child,ids));}
    public static List<String> missing(String prose,String contentJson) {
        var types=new HashSet<String>();try{collect(new ObjectMapper().readTree(Objects.toString(contentJson,"{}")),types);}catch(Exception ignored){ }
        String text=Objects.toString(prose,"").toLowerCase(Locale.ROOT);var issues=new ArrayList<String>();
        for(String type:List.of("FIGURE","TABLE","CHART")) {
            String word=type.toLowerCase(Locale.ROOT);
            boolean mentioned=text.matches("(?s).*\\b"+word+"\\s+(?:\\d|below|above|illustrates|shows|represents|presents).*|.*\\b(?:shown|represented|illustrated|depicted)\\s+in\\s+(?:the\\s+)?"+word+"\\b.*");
            if(mentioned&&!types.contains(type))issues.add("MISSING_REFERENCED_"+type);
        }
        return issues;
    }
    public static List<String> missing(String prose,String contentJson,Collection<String> registeredLabels) {
        var issues=new LinkedHashSet<>(missing(prose,contentJson));
        var labels=registeredLabels.stream().map(label->label.toUpperCase(Locale.ROOT).replaceAll("\\s+","")).collect(java.util.stream.Collectors.toSet());
        var resolved=new HashSet<String>();var unresolved=new HashSet<String>();
        var references=java.util.regex.Pattern.compile("(?i)\\b(Figure|Table|Chart)\\s+([A-Z0-9]+(?:\\.[A-Z0-9]+)*)").matcher(Objects.toString(prose,""));
        while(references.find()) {
            String type=references.group(1).toUpperCase(Locale.ROOT),number=references.group(2).toUpperCase(Locale.ROOT);
            if(!number.matches(".*[0-9].*|[IVXLCDM]+"))continue;
            if(!labels.contains((type.equals("CHART")?"FIGURE":type)+number)){issues.add("MISSING_REFERENCED_"+type);unresolved.add(type);}else resolved.add(type);
        }
        // Numbered cross-references may legitimately point to artifacts elsewhere in the report.
        // A promise of an artifact "below/above" still requires a local node.
        for(String type:resolved)if(!unresolved.contains(type)&&!Objects.toString(prose,"").matches("(?is).*\\b"+type+"\\s+(?:below|above)\\b.*"))issues.remove("MISSING_REFERENCED_"+type);
        return List.copyOf(issues);
    }
    private static void collect(JsonNode node,Set<String> types){if(node==null)return;String type=node.path("type").asText();if(type.equals("figure")||type.equals("image")||type.equals("chart")){types.add("FIGURE");if(type.equals("chart")||node.path("attrs").path("artifactType").asText().equals("CHART"))types.add("CHART");}if(type.equals("table"))types.add("TABLE");node.path("content").forEach(child->collect(child,types));}
    public static boolean staleEvidenceStatement(String text,long citations){return citations>0&&Objects.toString(text,"").matches("(?is).*\\bno\\s+(?:(?:relevant|scholarly|external|research)\\s+)*(?:evidence|sources?|literature)\\s+(?:was|were|has been|had been)\\s+(?:supplied|provided|available|retrieved).*" );}
}
