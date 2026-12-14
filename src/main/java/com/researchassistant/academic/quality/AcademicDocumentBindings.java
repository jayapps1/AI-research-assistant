package com.researchassistant.academic.quality;

import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Component;
import java.util.*;

/** Reads structured editor bindings without trusting display labels or fetching external resources. */
@Component
public class AcademicDocumentBindings {
    public record Problem(String code,String message) {}
    public record Bindings(Set<UUID> references,Set<UUID> evidence,List<Problem> problems) {}
    private final ObjectMapper json=new ObjectMapper();
    public Bindings inspect(String content) {
        var references=new LinkedHashSet<UUID>();var evidence=new LinkedHashSet<UUID>();var problems=new ArrayList<Problem>();
        if(content!=null&&!content.isBlank())try{inspect(json.readTree(content),references,evidence,problems);}
        catch(Exception e){problems.add(new Problem("INVALID_DOCUMENT_STRUCTURE","The editor document structure could not be validated. Review it before finalization."));}
        return new Bindings(Collections.unmodifiableSet(references),Collections.unmodifiableSet(evidence),List.copyOf(problems));
    }
    private void inspect(JsonNode node,Set<UUID> references,Set<UUID> evidence,List<Problem> problems) {
        String type=node.path("type").asText();
        if(type.equals("citation"))addId(node.path("attrs").path("referenceId").asText(),references,problems,"INVALID_EDITOR_CITATION","A citation has an invalid reference binding. Review it before finalization.");
        if(type.equals("figure")||type.equals("figureReference"))addId(node.path("attrs").path("figureId").asText(node.path("attrs").path("evidenceId").asText()),evidence,problems,"BROKEN_FIGURE_BINDING","A figure or figure reference has no valid evidence binding. Review the figure.");
        if(type.equals("table")&&!node.path("attrs").path("evidenceId").asText().isBlank())addId(node.path("attrs").path("evidenceId").asText(),evidence,problems,"BROKEN_TABLE_BINDING","A table has an invalid evidence binding.");
        if(type.equals("table")&&(node.path("content").isEmpty()||!node.path("content").isArray()))problems.add(new Problem("EMPTY_TABLE","A table contains no rows. Complete or remove it before finalization."));
        if(type.equals("tableRow")&&(node.path("content").isEmpty()||!node.path("content").isArray()))problems.add(new Problem("EMPTY_TABLE_ROW","A table row contains no cells. Review the table structure."));
        var adjacent=new HashSet<String>();
        for(var child:node.path("content")) {
            if("citation".equals(child.path("type").asText())) {
                if(!adjacent.add(child.path("attrs").path("referenceId").asText()))problems.add(new Problem("DUPLICATE_CITATION","The same reference is repeated in one adjacent citation group. Presentation is deduplicated; review the claim bindings."));
            } else if(!"text".equals(child.path("type").asText())||!child.path("text").asText().isBlank())adjacent.clear();
            inspect(child,references,evidence,problems);
        }
    }
    private void addId(String raw,Set<UUID> ids,List<Problem> problems,String code,String message) {
        try{ids.add(UUID.fromString(raw));}catch(IllegalArgumentException e){problems.add(new Problem(code,message));}
    }
}
