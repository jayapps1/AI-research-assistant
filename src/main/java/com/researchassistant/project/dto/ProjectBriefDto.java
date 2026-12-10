package com.researchassistant.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.researchassistant.project.entity.*;
import java.util.*;

public record ProjectBriefDto(
    DevelopmentType developmentType,
    @Size(max=5000) String problemBeingAddressed,
    @Size(max=5000) String proposedSolution,
    @JsonDeserialize(using=BriefListDeserializer.class)
    @tools.jackson.databind.annotation.JsonDeserialize(using=BriefListJackson3Deserializer.class)
    @Size(max=50) List<@Size(max=1000) String> targetUsers,
    @JsonDeserialize(using=BriefListDeserializer.class)
    @tools.jackson.databind.annotation.JsonDeserialize(using=BriefListJackson3Deserializer.class)
    @Size(max=50) List<@Size(max=1000) String> coreFeatures,
    @Size(max=5000) String scope,
    @Size(max=5000) String projectContext,
    @Size(max=5000) String expectedOutput,
    @Size(max=50) List<@Size(max=1000) String> scopeBoundaries,
    @Size(max=50) List<@Size(max=1000) String> expectedOutputs,
    @Size(max=50) List<@Size(max=1000) String> expectedImpacts,
    @Size(max=50) List<@Size(max=1000) String> revenueStreams,
    @Size(max=50) List<@Size(max=1000) String> stakeholders,
    @com.fasterxml.jackson.annotation.JsonAlias("customFields")
    @Size(max=40) List<@Valid Detail> customDetails
) {
    public enum FieldType { TEXT, LONG_TEXT, NUMBER, DATE, BOOLEAN, SINGLE_SELECT, MULTI_VALUE, URL }
    public enum FieldStatus { IDEA, PLANNED, PREFERRED, CONFIRMED, IMPLEMENTED, TESTED, VERIFIED }
    public record Detail(@NotBlank @Size(max=120) String label, @Size(max=5000) String value,
            @Size(max=80) @Pattern(regexp="[A-Za-z0-9_-]+") String fieldKey, FieldType type,
            @Size(max=60) String category, FieldStatus status,
            @Size(max=50) List<@Size(max=5000) String> values,
            @Size(max=50) List<@Size(max=1000) String> options) {
        public Detail(String label,String value) { this(label,value,null,null,null,null,null,null); }
        public Detail {
            label=Objects.toString(label,"").trim();
            fieldKey=fieldKey==null?UUID.randomUUID().toString():fieldKey;
            type=type==null?FieldType.TEXT:type;
            status=status==null?FieldStatus.PLANNED:status;
            category=category==null?null:category.trim();
            values=values==null?clean(value==null?List.of():List.of(value)):clean(values);
            value=values.isEmpty()?"":values.getFirst(); options=clean(options);
        }
        @AssertTrue(message="Custom field value does not match its type or available choices.")
        @com.fasterxml.jackson.annotation.JsonIgnore
        public boolean isValueValid() {
            if(type!=FieldType.MULTI_VALUE && values.size()>1)return false;
            try {
                for(String v:values) switch(type) {
                    case NUMBER -> new java.math.BigDecimal(v);
                    case DATE -> java.time.LocalDate.parse(v);
                    case BOOLEAN -> { if(!Set.of("true","false").contains(v))return false; }
                    case URL -> { var u=java.net.URI.create(v); if(!Set.of("http","https").contains(u.getScheme()) || u.getHost()==null)return false; }
                    case SINGLE_SELECT -> { if(!options.isEmpty()&&!options.contains(v))return false; }
                    default -> { }
                }
                return true;
            }catch(IllegalArgumentException|java.time.format.DateTimeParseException invalid){return false;}
        }
    }
    public ProjectBriefDto {
        targetUsers=clean(targetUsers); coreFeatures=clean(coreFeatures); scopeBoundaries=clean(scopeBoundaries);
        expectedOutputs=clean(expectedOutputs); expectedImpacts=clean(expectedImpacts);
        revenueStreams=clean(revenueStreams); stakeholders=clean(stakeholders);
        customDetails=customDetails==null?List.of():customDetails.stream().filter(Objects::nonNull)
                .filter(d->!d.label().isEmpty() || !d.values().isEmpty()).toList();
    }
    @AssertTrue(message="Custom field names and stable keys must be unique within the project brief.")
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isCustomFieldIdentityValid() {
        var labels=new HashSet<String>(); var keys=new HashSet<String>();
        return customDetails.stream().allMatch(d->labels.add(d.label().toLowerCase(Locale.ROOT))
                && (d.fieldKey()==null||keys.add(d.fieldKey())));
    }
    @com.fasterxml.jackson.annotation.JsonProperty(access=com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public List<String> getConflicts() { return ProjectBriefContext.conflicts(this); }
    @com.fasterxml.jackson.annotation.JsonProperty(access=com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public String getContextSummary() { return ProjectBriefContext.summary(this,null); }
    private static List<String> clean(List<String> values) {
        return values==null?List.of():values.stream().filter(Objects::nonNull).map(String::trim).filter(s->!s.isEmpty()).distinct().toList();
    }
    public ProjectBrief toValue() {
        var v=new ProjectBrief(); v.setDevelopmentType(developmentType);
        v.setProblemBeingAddressed(problemBeingAddressed); v.setProposedSolution(proposedSolution);
        v.setScope(scope); v.setProjectContext(projectContext); v.setExpectedOutput(expectedOutput);
        add(v,"TARGET_USER",targetUsers); add(v,"CORE_FEATURE",coreFeatures); add(v,"SCOPE",scopeBoundaries);
        add(v,"OUTPUT",expectedOutputs); add(v,"IMPACT",expectedImpacts); add(v,"REVENUE",revenueStreams); add(v,"STAKEHOLDER",stakeholders);
        customDetails.forEach(d->{
            String key=d.fieldKey()==null?UUID.randomUUID().toString():d.fieldKey();
            for(String value:d.values().isEmpty()?List.of(""):d.values())v.getItems().add(customItem(d,key,value,"VALUE"));
            for(String option:d.options())v.getItems().add(customItem(d,key,option,"OPTION"));
        });
        return v;
    }
    public ProjectBriefDto withCustomDetails(List<Detail> details){return new ProjectBriefDto(developmentType,problemBeingAddressed,proposedSolution,targetUsers,coreFeatures,scope,projectContext,expectedOutput,scopeBoundaries,expectedOutputs,expectedImpacts,revenueStreams,stakeholders,details);}
    public static ProjectBriefDto empty(){return new ProjectBriefDto(null,null,null,List.of(),List.of(),null,null,null,List.of(),List.of(),List.of(),List.of(),List.of(),List.of());}
    private static ProjectBriefItem customItem(Detail d,String key,String value,String kind) {
        var item=new ProjectBriefItem("CUSTOM",d.label(),value);
        item.setFieldKey(key); item.setFieldType(d.type().name()); item.setCustomCategory(d.category());
        item.setFieldStatus(d.status().name()); item.setValueKind(kind); return item;
    }
    private static void add(ProjectBrief v,String category,List<String> values) {
        values.forEach(value->v.getItems().add(new ProjectBriefItem(category,null,value)));
    }
    private static List<String> items(ProjectBrief v,String category) {
        return v.getItems().stream().filter(i->category.equals(i.getCategory())).map(ProjectBriefItem::getValue).toList();
    }
    private static List<String> legacy(String value) { return value==null?List.of():Arrays.asList(value.split("\\r?\\n|;")); }
    public static ProjectBriefDto from(ProjectBrief v) {
        if(v==null)return null;
        var users=items(v,"TARGET_USER"); var features=items(v,"CORE_FEATURE");
        return new ProjectBriefDto(v.getDevelopmentType(),v.getProblemBeingAddressed(),v.getProposedSolution(),
                users.isEmpty()?legacy(v.getTargetUsers()):users, features.isEmpty()?legacy(v.getCoreFeatures()):features,
                v.getScope(),v.getProjectContext(),v.getExpectedOutput(),items(v,"SCOPE"),items(v,"OUTPUT"),items(v,"IMPACT"),items(v,"REVENUE"),items(v,"STAKEHOLDER"),
                details(v));
    }
    private static List<Detail> details(ProjectBrief v) {
        Map<String,List<ProjectBriefItem>> grouped=new LinkedHashMap<>();
        for(var item:v.getItems())if("CUSTOM".equals(item.getCategory()))
            grouped.computeIfAbsent(item.getFieldKey()==null?UUID.randomUUID().toString():item.getFieldKey(), k->new ArrayList<>()).add(item);
        return grouped.entrySet().stream().map(e->{
            var first=e.getValue().getFirst();
            return new Detail(first.getLabel(),null,e.getKey(),first.getFieldType()==null?FieldType.TEXT:FieldType.valueOf(first.getFieldType()),
                first.getCustomCategory(),first.getFieldStatus()==null?FieldStatus.PLANNED:FieldStatus.valueOf(first.getFieldStatus()),
                e.getValue().stream().filter(i->!"OPTION".equals(i.getValueKind())).map(ProjectBriefItem::getValue).toList(),
                e.getValue().stream().filter(i->"OPTION".equals(i.getValueKind())).map(ProjectBriefItem::getValue).toList());
        }).toList();
    }
}
