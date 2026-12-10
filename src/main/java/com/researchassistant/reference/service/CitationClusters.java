package com.researchassistant.reference.service;

import java.util.*;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Presentation-only clustering. Canonical reference IDs and citation usages are retained. */
public final class CitationClusters {
    public static String combine(Collection<String> labels) {
        var values=labels.stream().filter(Objects::nonNull).map(String::trim).filter(v->!v.isBlank()).distinct().toList();
        if(values.isEmpty())return "";if(values.size()==1)return values.getFirst();
        if(values.stream().allMatch(v->v.matches("\\([^()]+(?:1[0-9]{3}|2[0-9]{3})[^()]*\\)")))return "("+String.join("; ",values.stream().map(v->v.substring(1,v.length()-1)).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList())+")";
        if(values.stream().allMatch(v->v.matches("\\[\\d+]")))return String.join(", ",values.stream().distinct().sorted(Comparator.comparingInt(v->Integer.parseInt(v.substring(1,v.length()-1)))).toList());
        return String.join(" ",values);
    }
    public static String text(String text) {
        if(text==null)return null;
        var matcher=Pattern.compile("(?:\\([^()\\n]+(?:1[0-9]{3}|2[0-9]{3})[^()\\n]*\\)\\s*){2,}|(?:\\[\\d+]\\s*){2,}").matcher(text);
        return matcher.replaceAll(group->{var parts=Pattern.compile("\\([^()]+\\)|\\[\\d+]").matcher(group.group());var values=new ArrayList<String>();while(parts.find())values.add(parts.group());return java.util.regex.Matcher.quoteReplacement(combine(values)+(group.group().endsWith(" ")?" ":""));});
    }
    public static void document(JsonNode node) {
        var children=node.path("content");var group=new ArrayList<ObjectNode>();
        for(var child:children) {
            if("citation".equals(child.path("type").asText())&&child instanceof ObjectNode object)group.add(object);
            else if(!("text".equals(child.path("type").asText())&&child.path("text").asText().isBlank())){flush(group);group.clear();}
            document(child);
        }
        flush(group);
    }
    private static void flush(List<ObjectNode> group) {
        if(group.size()<2)return;
        var labels=new ArrayList<String>();var ids=new HashSet<String>();
        for(var node:group)if(ids.add(node.path("attrs").path("referenceId").asText()))labels.add(node.path("attrs").path("label").asText());
        String combined=combine(labels);
        if(combined.isBlank())return;
        for(int i=0;i<group.size();i++){var attrs=group.get(i).withObject("/attrs");attrs.put("label",i==0?combined:"");attrs.put("clusterMember",i>0);}
    }
}
