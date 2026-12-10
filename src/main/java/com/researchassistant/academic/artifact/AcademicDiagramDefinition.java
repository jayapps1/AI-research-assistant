package com.researchassistant.academic.artifact;

import com.fasterxml.jackson.databind.*;
import com.researchassistant.evidence.service.VisualReferenceException;
import java.util.*;
import java.util.regex.*;

/** Executable-free technical figure specification shared by commands and legacy generated figures. */
public record AcademicDiagramDefinition(String title,List<Node> nodes,List<Edge> edges) {
    public enum Shape { PROCESS, DECISION, INPUT_OUTPUT, TERMINATOR, DATABASE }
    public record Node(String id,String label,Shape shape,String group) {}
    public record Edge(String from,String to,String label) {}
    public AcademicDiagramDefinition {
        nodes=List.copyOf(nodes);edges=List.copyOf(edges);
        if(nodes.size()<2||nodes.size()>32||edges.size()>64)invalid("Use between two and 32 nodes, with at most 64 relationships.");
        Set<String> ids=new HashSet<>();
        for(var n:nodes)if(n.id()==null||!n.id().matches("[A-Za-z0-9_-]{1,64}")||!ids.add(n.id())||n.label()==null||n.label().isBlank()||n.label().length()>240||n.shape()==null||Objects.toString(n.group(),"").length()>100)invalid("Diagram node identifiers, labels or types are invalid.");
        for(var e:edges)if(!ids.contains(e.from())||!ids.contains(e.to())||Objects.toString(e.label(),"").length()>100)invalid("Every relationship must reference existing nodes and have a short label.");
        title=Objects.toString(title,"Proposed system structure");if(title.length()>160)invalid("Shorten the figure title.");
    }
    public void requireFlowchartSemantics() {
        if(edges.isEmpty())invalid("A flowchart needs directional relationships.");
        for(var n:nodes)if(n.shape()==Shape.DECISION) {
            var branches=edges.stream().filter(e->e.from().equals(n.id())).toList();
            if(branches.size()<2||branches.stream().anyMatch(e->e.label()==null||e.label().isBlank())||branches.stream().map(Edge::label).distinct().count()!=branches.size())
                throw new VisualReferenceException("FLOWCHART_BRANCH_REQUIRED","Each decision needs at least two distinctly labelled outgoing branches, such as Yes and No.");
        }
    }
    public void requireGrounded(String context) {
        Set<String> supplied=tokens(context);
        Set<String> structural=tokens("the a an and or to of for in on with from by proposed system project architecture layer users user process start end input output decision data presentation communication application external service services component components actor actors database workflow flow yes no valid invalid accept reject processing interface client server store validation check");
        for(var node:nodes) {
            var words=tokens(node.label()+" "+Objects.toString(node.group(),""));words.removeAll(structural);words.removeAll(supplied);
            if(!words.isEmpty())throw new VisualReferenceException("DIAGRAM_CONTEXT_MISMATCH","The proposed diagram contains labels not established in the supplied project context. Use the declared component names or supply explicit workflow steps.");
        }
    }
    private static Set<String> tokens(String text){var result=new HashSet<String>();var m=Pattern.compile("[\\p{L}\\p{N}]+",Pattern.UNICODE_CHARACTER_CLASS).matcher(Objects.toString(text,"").toLowerCase(Locale.ROOT));while(m.find())result.add(m.group());return result;}
    public static AcademicDiagramDefinition fromJson(JsonNode root) {
        var nodes=new ArrayList<Node>();var edges=new ArrayList<Edge>();
        for(var n:root.path("nodes")) {
            Shape shape;try{shape=Shape.valueOf(n.path("type").asText("PROCESS").toUpperCase(Locale.ROOT));}catch(Exception e){throw new VisualReferenceException("DIAGRAM_DEFINITION_INVALID","Unsupported node shape.");}
            nodes.add(new Node(n.path("id").asText(),n.path("label").asText(),shape,n.path("group").asText("")));
        }
        for(var e:root.path("edges"))edges.add(new Edge(e.path("from").asText(),e.path("to").asText(),e.path("label").asText("")));
        return new AcademicDiagramDefinition(root.path("title").asText("Proposed system structure"),nodes,edges);
    }
    public static AcademicDiagramDefinition components(List<String> labels) {
        var nodes=new ArrayList<Node>();for(String label:labels)nodes.add(new Node("n"+nodes.size(),label,Shape.PROCESS,""));
        return new AcademicDiagramDefinition("Project components",nodes,List.of());
    }
    public static AcademicDiagramDefinition sequence(String instruction) {
        var labels=Arrays.stream(instruction.split("\\s*(?:->|;)\\s*")).filter(s->!s.isBlank()).toList();
        if(labels.size()<2)throw new VisualReferenceException("FLOWCHART_STEPS_REQUIRED","Supply steps separated by ->, or a labelled branching definition such as Start --> Check{Valid?}; Check -->|Yes| End; Check -->|No| Start.");
        var nodes=new ArrayList<Node>();var edges=new ArrayList<Edge>();
        for(String label:labels){String id="n"+nodes.size();var shape=label.matches("(?i)start|end|stop|begin")?Shape.TERMINATOR:label.endsWith("?")?Shape.DECISION:Shape.PROCESS;nodes.add(new Node(id,label,shape,""));if(nodes.size()>1)edges.add(new Edge("n"+(nodes.size()-2),id,""));}
        var result=new AcademicDiagramDefinition("Proposed workflow",nodes,edges);result.requireFlowchartSemantics();return result;
    }
    /** Safe Mermaid flowchart subset: text/shape declarations and labelled directed edges only. */
    public static AcademicDiagramDefinition mermaid(String definition) {
        String text=definition.replaceFirst("(?is)^\\s*(?:flowchart|graph)\\s+(?:TD|TB|LR|RL|BT)\\s*;?","");
        var nodes=new LinkedHashMap<String,Node>();var edges=new ArrayList<Edge>();String group="";
        Pattern arrow=Pattern.compile("\\s*(?:-->|->)(?:\\|([^|]{1,100})\\|)?\\s*");
        for(String line:text.split("[;\\r\\n]+")) {
            line=line.trim();if(line.isBlank()||line.startsWith("%%"))continue;
            if(line.startsWith("subgraph ")){group=line.substring(9).trim().replace('"',' ');continue;}
            if(line.equals("end")){group="";continue;}
            if(line.matches("(?i)^(?:style|classDef|class|click|linkStyle).*"))continue;
            Matcher match=arrow.matcher(line);int offset=0;String previous=null,pending="";
            while(match.find()) {
                String node=parseNode(line.substring(offset,match.start()),group,nodes);
                if(previous!=null)edges.add(new Edge(previous,node,pending));previous=node;pending=Objects.toString(match.group(1),"");offset=match.end();
            }
            String last=parseNode(line.substring(offset),group,nodes);if(previous!=null)edges.add(new Edge(previous,last,pending));
        }
        return new AcademicDiagramDefinition("Proposed system structure",new ArrayList<>(nodes.values()),edges);
    }
    private static String parseNode(String text,String group,Map<String,Node> nodes) {
        var m=Pattern.compile("^\\s*([A-Za-z0-9_-]{1,64})(.*)$",Pattern.DOTALL).matcher(text);if(!m.matches())throw new VisualReferenceException("DIAGRAM_DEFINITION_INVALID","Use labelled nodes and directional arrows in the technical definition.");
        String id=m.group(1),spec=m.group(2).strip(),label=id;Shape shape=Shape.PROCESS;
        if(!spec.isEmpty()) {
            if(spec.startsWith("([")&&spec.endsWith("])")){shape=Shape.TERMINATOR;label=spec.substring(2,spec.length()-2);}
            else if(spec.startsWith("[(")&&spec.endsWith(")]")){shape=Shape.DATABASE;label=spec.substring(2,spec.length()-2);}
            else if(spec.startsWith("[/")&&spec.endsWith("/]")){shape=Shape.INPUT_OUTPUT;label=spec.substring(2,spec.length()-2);}
            else if(spec.startsWith("{")&&spec.endsWith("}")){shape=Shape.DECISION;label=spec.substring(1,spec.length()-1);}
            else if(spec.startsWith("[")&&spec.endsWith("]"))label=spec.substring(1,spec.length()-1);
            else if(spec.startsWith("(")&&spec.endsWith(")")){shape=Shape.TERMINATOR;label=spec.substring(1,spec.length()-1);}
            else throw new VisualReferenceException("DIAGRAM_DEFINITION_INVALID","Unsupported diagram syntax. Use process [], decision {}, input/output [/ /], database [( )], or terminal ([ ]) shapes.");
            label=label.replaceAll("^\"|\"$","").replaceAll("(?i)<br\\s*/?>"," ");
        } else if(nodes.containsKey(id))return id;
        if(label.matches("(?i)start|end|stop|begin"))shape=Shape.TERMINATOR;
        nodes.put(id,new Node(id,label,shape,group));return id;
    }
    public static final Pattern BLOCK=Pattern.compile("(?s)```academic_diagram\\s*(.*?)```");
    public static String withoutDefinitions(String prose){return BLOCK.matcher(prose).replaceAll("").strip();}
    private static void invalid(String message){throw new VisualReferenceException("DIAGRAM_DEFINITION_INVALID",message);}
}
