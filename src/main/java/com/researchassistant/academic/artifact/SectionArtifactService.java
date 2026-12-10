package com.researchassistant.academic.artifact;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.researchassistant.academic.context.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.service.ReportRichTextService;
import com.researchassistant.common.storage.*;
import com.researchassistant.evidence.entity.*;
import com.researchassistant.evidence.repository.ProjectEvidenceRepository;
import com.researchassistant.identity.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import java.io.ByteArrayInputStream;
import java.util.*;
import java.util.regex.Pattern;

/** Request-local artifact execution and immutable previews, shared by every section depth and discipline. */
@Service
public class SectionArtifactService {
    public record Outcome(UUID id,String type,String instruction,String status,String code,String message,JsonNode node,JsonNode provenance) {
        // Spring's Jackson 3 HTTP mapper must receive ordinary JSON values rather
        // than treating the internal Jackson 2 tree as a Java bean.
        @com.fasterxml.jackson.annotation.JsonValue
        public Map<String,Object> wireValue() {
            var mapper=new ObjectMapper();var result=new LinkedHashMap<String,Object>();
            result.put("id",id);result.put("type",type);result.put("instruction",instruction);
            result.put("status",status);result.put("code",code);result.put("message",message);
            result.put("node",node==null?null:mapper.convertValue(node,Object.class));
            result.put("provenance",provenance==null?null:mapper.convertValue(provenance,Object.class));
            return result;
        }
    }
    public record Preview(String contentJson,List<Outcome> artifacts) {}
    private final JdbcTemplate jdbc;private final ReportRichTextService rich;private final AcademicArtifactRenderer renderer;
    private final ProjectEvidenceRepository evidence;private final ObjectStorageService storage;private final StorageObjectMetadataService objects;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.transaction.PlatformTransactionManager artifactTransactions;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.repository.ProjectReferenceRepository projectReferences;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.service.CitationFormattingService citationFormatter;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.analysis.repository.ResearchReportCitationRepository reportCitations;
    @org.springframework.beans.factory.annotation.Autowired private List<AcademicVisualGenerationProvider> visualProviders=List.of();
    public boolean imageGenerationAvailable(){return visualProviders.stream().anyMatch(AcademicVisualGenerationProvider::available);}
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    @Value("${app.ai.artifacts.diagrams.enabled:true}") private boolean diagramsEnabled=true;
    public SectionArtifactService(JdbcTemplate jdbc,ReportRichTextService rich,AcademicArtifactRenderer renderer,ProjectEvidenceRepository evidence,ObjectStorageService storage,StorageObjectMetadataService objects){this.jdbc=jdbc;this.rich=rich;this.renderer=renderer;this.evidence=evidence;this.storage=storage;this.objects=objects;}
    @Transactional
    public Preview preview(UUID query,UUID section,AcademicProjectContext context,User user,String original,String prose,GenerationInstructions instructions) {
        return preview(query,section,context,user,original,prose,instructions,List.of(),List.of());
    }
    @Transactional
    public Preview preview(UUID query,UUID section,AcademicProjectContext context,User user,String original,String prose,GenerationInstructions instructions,List<UUID> referenceIds,List<String> referenceConcepts) {
        var document=(ObjectNode)read(rich.markdownToDocumentJson(AcademicDiagramDefinition.withoutDefinitions(prose)));var results=new ArrayList<Outcome>();
        for(int artifactIndex=0;artifactIndex<instructions.artifacts().size();artifactIndex++) {
            var request=instructions.artifacts().get(artifactIndex);final int currentArtifact=artifactIndex;
            Outcome result;
            try{var isolated=new TransactionTemplate(artifactTransactions);isolated.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);isolated.setReadOnly(true);result=isolated.execute(tx->execute(query,section,context,request,user,referenceIds,referenceConcepts,prose,currentArtifact));}catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(SectionArtifactService.class).error("Artifact execution failed: projectId={} sectionId={} queryId={} type={}",context.projectId(),section,query,request.type(),failure);result=new Outcome(UUID.randomUUID(),request.type(),request.instruction(),"FAILED",failure instanceof com.researchassistant.common.error.CodedApiException coded?coded.getCode():"ARTIFACT_GENERATION_FAILED",failure instanceof com.researchassistant.common.error.CodedApiException?failure.getMessage():"The artifact could not be generated. Successful prose and artifacts are retained.",null,null);}
            results.add(result);
            if(result.node()!=null){if(request.type().equals("TABLE")){var caption=(ObjectNode)paragraph("Table: "+request.instruction());caption.put("type","caption").putObject("attrs").put("captionFor",result.id().toString());document.withArray("content").add(caption);}document.withArray("content").add(result.node());if(!request.type().equals("TABLE"))document.withArray("content").add(paragraph(!request.type().equals("CHART")?"This project visual depicts supplied concepts or an explicitly supplied sequence; it does not establish implementation or empirical results.":"The chart visualizes the supplied numeric values. Its provenance identifies the source and no values have been inferred."));}
        }
        String content=write(document);
        jdbc.update("insert into academic_artifact_previews(query_id,project_id,section_id,created_by,temporary_instructions,content_json,artifacts_json) values(?,?,?,?,?,?,?)",query,context.projectId(),section,user.getId(),Objects.toString(original,""),content,write(results));
        return new Preview(content,List.copyOf(results));
    }
    private Outcome execute(UUID query,UUID section,AcademicProjectContext c,GenerationInstructions.Request request,User user,List<UUID> referenceIds,List<String> referenceConcepts,String prose,int artifactIndex) {
        UUID id=UUID.randomUUID();String instruction=request.instruction();var provenance=json.createObjectNode().put("instruction",instruction).put("projectId",c.projectId().toString()).put("sectionId",section.toString()).put("queryId",query.toString());
        provenance.put("generatedAt",java.time.OffsetDateTime.now().toString()).put("rendererVersion","2");
        provenance.set("temporaryReferenceIds",json.valueToTree(referenceIds));
        var persistentIds=new LinkedHashSet<UUID>();
        for(UUID reference:referenceIds) persistentIds.addAll(jdbc.queryForList("select project_evidence_id from temporary_visual_references where id=? and project_id=? and created_by=? and expires_at>now() and project_evidence_id is not null",UUID.class,reference,c.projectId(),user.getId()));
        provenance.set("persistentEvidenceIds",json.valueToTree(persistentIds));
        if(!CommandDefinitionRegistry.EXECUTION_TYPES.contains(request.type()))throw new IllegalArgumentException("No executor for artifact type: "+request.type());
        if(request.type().equals("CITATION")) {
            int count=jdbc.queryForObject("select count(*) from answer_citations ac join grounded_answers ga on ga.id=ac.answer_id join rag_queries q on q.id=ga.query_id join rag_conversations rc on rc.id=q.conversation_id where ga.query_id=? and rc.project_id=?",Integer.class,query,c.projectId());
            if(count==0)return fail(id,request,"CITATION_SOURCE_REQUIRED","No validated citations were returned. Select relevant indexed project sources and retry.");
            provenance.put("source","GROUNDED_ANSWER_CITATIONS").put("citationCount",count);
            return new Outcome(id,"CITATION",instruction,"READY",null,"Citations are bound in the generated prose.",null,provenance);
        }
        if(request.type().equals("TABLE")) {
            var rows=new ArrayList<List<String>>();var refs=new ArrayList<UUID>();
            if(instruction.toLowerCase(Locale.ROOT).matches(".*(?:review|literature|studies|systems|sources|theories|competitor).*")) {
                var sources=jdbc.queryForList("""
                    select distinct on (p.id) p.id as project_reference_id,p.reference_id,e.chunk_id,e.text_snapshot,r.title
                    from rag_query_evidence e join answer_citations ac on ac.query_evidence_id=e.id join grounded_answers ga on ga.id=ac.answer_id and ga.query_id=e.query_id join documents d on d.id=e.document_id
                    join reference_source_links l on l.document_id=d.id and (l.document_version_id is null or l.document_version_id=e.document_version_id) join project_references p on p.reference_id=l.reference_id and p.project_id=d.project_id
                    join reference_entries r on r.id=p.reference_id where e.query_id=? and d.project_id=? and p.status='ACTIVE' and p.available_for_citation=true order by p.id,e.evidence_ordinal limit 12
                    """,query,c.projectId());
                for(var source:sources){rows.add(List.of(Objects.toString(source.get("title"),"Reviewed source"),attribute(Objects.toString(source.get("text_snapshot"),"Not reported")),"Not established beyond the reviewed passage"));refs.add((UUID)source.get("reference_id"));}
                if(rows.isEmpty())return fail(id,request,"TABLE_EVIDENCE_REQUIRED","No suitable reviewed evidence is available for this table.");
                provenance.set("reviewedEvidence",json.valueToTree(sources));
            } else {
            for(var decision:c.decisions())if(decision.status().equals("APPROVED")&&new ProjectContextSelector().relevant(new com.researchassistant.project.dto.ProjectBriefDto.Detail(decision.label(),decision.value()),SectionSemanticPurpose.METHODOLOGY,instruction))rows.add(List.of(decision.label(),decision.value(),"User-approved project decision"));
                if(c.brief()!=null)for(var d:c.brief().customDetails())if(!d.values().isEmpty()&&new ProjectContextSelector().relevant(d,SectionSemanticPurpose.METHODOLOGY,instruction))rows.add(List.of(d.label(),String.join("; ",d.values()),"Project-defined plan / decision"));
                if(rows.isEmpty()&&!Objects.toString(c.methodology(),"").isBlank())rows.add(List.of("Recorded approach",c.methodology(),"Project-defined method"));
                if(rows.isEmpty()&&c.brief()!=null)for(String component:c.brief().coreFeatures())rows.add(List.of("Planned activity / component",component,"Purpose not separately specified"));
                if(rows.isEmpty())return fail(id,request,"TABLE_CONTEXT_REQUIRED","Add relevant project methods/details or reviewed sources before creating this table.");
                provenance.put("source","PROJECT_FACTS");
            }
            var table=json.createObjectNode().put("type","table");var attrs=table.putObject("attrs");attrs.put("evidenceId",id.toString()).put("caption",instruction).put("tableLabel","Table").put("sourceNote",refs.isEmpty()?"Project-defined context; not external scholarly evidence":"Reviewed evidence; unavailable details remain unestablished");
            var content=table.putArray("content");content.add(row(List.of(refs.isEmpty()?"Detail":"Source",refs.isEmpty()?"Declared value":"Reviewed evidence",refs.isEmpty()?"Basis":"Limit of comparison"),true,null,""));
            for(int i=0;i<rows.size();i++)content.add(row(rows.get(i),false,refs.isEmpty()?null:refs.get(i),refs.isEmpty()?"":citationLabel(c,section,refs.get(i),i+1)));
            attrs.set("provenance",provenance);return new Outcome(id,"TABLE",instruction,"READY",null,null,table,provenance);
        }
        List<String> labels=new ArrayList<>();List<Double> numbers=new ArrayList<>();String kind="BAR";
        AcademicDiagramDefinition technical=null;
        if(Set.of("DIAGRAM","FLOWCHART").contains(request.type())) {
            // Explicit user relationships are authoritative. A model-generated
            // definition must not replace supplied branches or their labels.
            if(instruction.matches("(?s).*(?:-->|\\[|\\{).*"))technical=AcademicDiagramDefinition.mermaid(instruction);
            var blocks=AcademicDiagramDefinition.BLOCK.matcher(prose);
            while(technical==null&&blocks.find()) {
                JsonNode candidate;
                try {candidate=json.readTree(blocks.group(1));}catch(Exception invalid){throw new com.researchassistant.evidence.service.VisualReferenceException("DIAGRAM_DEFINITION_INVALID","The structured figure definition was invalid. Prose is retained; regenerate or provide explicit steps.");}
                if(candidate.path("artifactIndex").asInt(-1)==artifactIndex) {
                    technical=AcademicDiagramDefinition.fromJson(candidate);
                    technical.requireGrounded(instruction+" "+referenceConcepts+" "+c.title()+" "+c.description()+" "+c.brief()+" "+c.decisions()+" "+c.methodology()+" "+c.objectives());
                    break;
                }
            }
            if(technical==null&&instruction.matches("(?s).*(?:-->|\\[|\\{).*"))technical=AcademicDiagramDefinition.mermaid(instruction);
            if(technical==null&&request.type().equals("FLOWCHART"))technical=AcademicDiagramDefinition.sequence(instruction);
            if(technical!=null&&request.type().equals("FLOWCHART"))technical.requireFlowchartSemantics();
        }
        if(request.type().equals("CHART")) {
            if(instruction.toUpperCase(Locale.ROOT).contains("SCATTER"))return fail(id,request,"CHART_DATA_REQUIRED","A scatter chart needs verified paired X/Y data. Use a bar, line or pie chart for the available single-series data.");
            for(String candidate:List.of("LINE","PIE"))if(instruction.toUpperCase(Locale.ROOT).contains(candidate))kind=candidate;
            var values=Pattern.compile("([\\p{L}][\\p{L} _-]{0,50})\\s*[:=]\\s*(-?\\d+(?:\\.\\d+)?)").matcher(instruction);
            while(values.find()&&labels.size()<20){labels.add(values.group(1).trim());numbers.add(Double.valueOf(values.group(2)));}
            if(!numbers.isEmpty())provenance.put("source","USER_SUPPLIED_NUMERIC_VALUES");
            if(numbers.isEmpty())for(var source:jdbc.queryForList("select a.id,a.summary,a.result_payload_json,r.dataset_id from analysis_results a join analysis_runs r on r.id=a.analysis_run_id where a.project_id=? and r.status='COMPLETED' and r.project_id=a.project_id and a.generated_by<>'AI_GENERATED' order by a.created_at desc limit 20",c.projectId())) {
                String requested=instruction.toLowerCase(Locale.ROOT);
                var explicit=Pattern.compile("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}").matcher(instruction);
                if(explicit.find()&&!requested.contains(source.get("id").toString())&&(source.get("dataset_id")==null||!requested.contains(source.get("dataset_id").toString())))continue;
                var payload=read(Objects.toString(source.get("result_payload_json"),"{}"));var ls=payload.path("labels");var ns=payload.path("values");
                var requestedTerms=com.researchassistant.reference.metadata.BibliographicIdentity.tokens(instruction);requestedTerms.removeAll(java.util.Set.of("chart","show","bar","line","pie","draw","data","the","available","results"));
                var suppliedTerms=com.researchassistant.reference.metadata.BibliographicIdentity.tokens(Objects.toString(source.get("summary"),"")+" "+ls.toString());
                if(!requested.contains(source.get("id").toString())&&!instruction.toLowerCase(Locale.ROOT).contains("available data")&&java.util.Collections.disjoint(requestedTerms,suppliedTerms))continue;
                if(ls.isArray()&&ns.isArray()&&ls.size()==ns.size()&&ns.size()>0&&ns.size()<=20) {
                    for(int i=0;i<ns.size();i++)if(ns.get(i).isNumber()&&Double.isFinite(ns.get(i).asDouble())){labels.add(ls.get(i).asText());numbers.add(ns.get(i).asDouble());}
                    if(numbers.size()!=ns.size()){labels.clear();numbers.clear();continue;}
                    provenance.put("analysisResultId",source.get("id").toString());if(source.get("dataset_id")!=null)provenance.put("datasetId",source.get("dataset_id").toString());provenance.put("source","COMPLETED_ANALYSIS_RESULT");break;
                }
            }
            if(numbers.isEmpty()) {
                var variables=jdbc.queryForList("select v.id,v.variable_name,v.label,v.type,v.dataset_id from dataset_variables v join research_datasets d on d.id=v.dataset_id where d.project_id=? and d.status='READY' and d.origin<>'AI_GENERATED' order by d.created_at desc,v.display_order",c.projectId()).stream().filter(v->{String text=instruction.toLowerCase(Locale.ROOT).replace('_',' ');var explicit=Pattern.compile("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}").matcher(instruction);if(explicit.find()&&!text.contains(v.get("dataset_id").toString())&&!text.contains(v.get("id").toString()))return false;return java.util.regex.Pattern.compile("(?i)\\b"+java.util.regex.Pattern.quote(v.get("variable_name").toString().replace('_',' '))+"\\b").matcher(text).find()||java.util.regex.Pattern.compile("(?i)\\b"+java.util.regex.Pattern.quote(v.get("label").toString())+"\\b").matcher(text).find();}).toList();
                if(variables.size()>1)return fail(id,request,"CHART_DATA_AMBIGUOUS","More than one dataset field matches. Specify the dataset and field before charting.");
                if(variables.size()==1) {
                    var variable=variables.getFirst();
                    var groups=jdbc.queryForList("select coalesce(c.label,x.category_code,x.string_value,x.integer_value::text,x.decimal_value::text,x.boolean_value::text) as label,count(*) as n from dataset_values x join dataset_records r on r.id=x.record_id left join dataset_variable_categories c on c.variable_id=x.variable_id and c.code=x.category_code where x.variable_id=? and r.dataset_id=? and x.missing=false group by 1 order by 1 limit 21",variable.get("id"),variable.get("dataset_id"));
                    if(groups.size()>20)return fail(id,request,"CHART_DATA_TOO_LARGE","This field has more than twenty categories. Supply a reviewed aggregation rather than silently dropping values.");
                    for(var group:groups)if(group.get("label")!=null){labels.add(group.get("label").toString());numbers.add(((Number)group.get("n")).doubleValue());}
                    if(!numbers.isEmpty())provenance.put("datasetId",variable.get("dataset_id").toString()).put("variableId",variable.get("id").toString()).put("field",variable.get("variable_name").toString()).put("source","PROJECT_DATASET").put("aggregation","COUNT_NON_MISSING_RECORDS");
                }
            }
            if(numbers.isEmpty())return fail(id,request,"CHART_DATA_REQUIRED","No suitable numeric data is available for this chart.");
            if(numbers.stream().anyMatch(v->!Double.isFinite(v)))return fail(id,request,"CHART_DATA_INVALID","Chart values must be finite numbers.");
            if(kind.equals("PIE")&&(numbers.stream().anyMatch(v->v<0)||numbers.stream().mapToDouble(Double::doubleValue).sum()<=0))return fail(id,request,"CHART_DATA_INVALID","A pie chart needs nonnegative values with a positive total.");
            provenance.put("chartType",kind);if(!provenance.has("aggregation"))provenance.put("aggregation","NONE");provenance.set("fieldsUsed",json.valueToTree(labels));provenance.set("values",json.valueToTree(numbers));
        } else {
            if(technical!=null)labels.addAll(technical.nodes().stream().map(AcademicDiagramDefinition.Node::label).toList());
            if(!diagramsEnabled)return fail(id,request,"IMAGE_GENERATION_UNAVAILABLE","The diagram provider is unavailable.");
            if(instruction.toLowerCase(Locale.ROOT).matches(".*\\b(?:actual|photograph|real-world|experimental result|study location|study site)\\b.*"))return fail(id,request,"EMPIRICAL_IMAGE_REQUIRED","Use an uploaded or verified project image for empirical evidence. A generated illustration cannot establish actual locations or results.");
            if(request.type().equals("IMAGE")&&!imageGenerationAvailable())return fail(id,request,"IMAGE_GENERATION_UNAVAILABLE","AI image generation is not currently available. Use /diagram for a technical figure.");

            if(technical==null) {
            labels.addAll(referenceConcepts);
            for(var decision:c.decisions())if(decision.status().equals("APPROVED")&&new ProjectContextSelector().relevant(new com.researchassistant.project.dto.ProjectBriefDto.Detail(decision.label(),decision.value()),SectionSemanticPurpose.METHODOLOGY,instruction))labels.add(decision.label()+": "+decision.value());
            if(c.brief()!=null){if(!Objects.toString(c.brief().proposedSolution(),"").isBlank())labels.add(c.brief().proposedSolution());labels.addAll(c.brief().coreFeatures());
                for(var detail:c.brief().customDetails())if(new ProjectContextSelector().relevant(detail,SectionSemanticPurpose.METHODOLOGY,instruction))for(String value:detail.values())labels.add(detail.label()+": "+value);}
            if(labels.isEmpty()&&!Objects.toString(c.methodology(),"").isBlank())labels.add(c.methodology());
            if(labels.size()<2)labels.addAll(c.objectives().stream().map(AcademicProjectContext.Artifact::text).toList());
            }
            labels=labels.stream().filter(v->!v.isBlank()).distinct().limit(24).toList();
            if(labels.size()<2)return fail(id,request,"IMAGE_CONTEXT_REQUIRED","Add at least two relevant project concepts/activities for a grounded conceptual diagram.");
            provenance.put("source","GENERATED_ILLUSTRATION").put("provider","LOCAL_PROJECT_DIAGRAM");provenance.set("concepts",json.valueToTree(labels));
        }
        byte[] png;
        if(request.type().equals("IMAGE")) {
            var generated=visualProviders.stream().filter(AcademicVisualGenerationProvider::available).findFirst().orElseThrow().generate(new AcademicVisualGenerationProvider.Request(c.projectId(),section,user.getId(),instruction,labels));
            png=generated.png();provenance.put("provider",generated.provider()).put("model",generated.model()).put("source","AI_GENERATED_ILLUSTRATION");
        } else if(request.type().equals("CHART"))png=renderer.chart(labels,numbers,kind);
        else {
            if(technical==null)technical=AcademicDiagramDefinition.components(labels);
            provenance.set("diagramDefinition",json.valueToTree(technical));
            provenance.put("provider","CONTROLLED_TECHNICAL_RENDERER").put("source","PROJECT_DESIGN_SYNTHESIS");
            png=new AcademicDiagramRenderer().render(technical);
        }
        var figure=json.createObjectNode().put("type","figure");var attrs=figure.putObject("attrs");
        attrs.put("figureId",id.toString()).put("evidenceId",id.toString()).put("src","data:image/png;base64,"+Base64.getEncoder().encodeToString(png)).put("alt",instruction).put("caption",request.type().equals("IMAGE")?"AI-generated illustration: "+instruction:instruction).put("figureLabel","Figure").put("artifactType",request.type()).put("definitionFormat","PROJECT_ARTIFACT_JSON").put("structuredDefinition",write(provenance));attrs.set("provenance",provenance);
        return new Outcome(id,request.type(),instruction,"READY",null,null,figure,provenance);
    }
    private String attribute(String passage){return "According to the reviewed source, "+passage.replaceAll("(?<=[.!?])\\s+"," According to the reviewed source, ");}
    private Outcome fail(UUID id,GenerationInstructions.Request request,String code,String message){return new Outcome(id,request.type(),request.instruction(),"FAILED",code,message,null,null);}
    @Transactional
    public Optional<Preview> find(UUID query,UUID section,UUID project,User user) {
        var rows=jdbc.queryForList("select * from academic_artifact_previews where query_id=? and project_id=? and section_id=? and created_by=?",query,project,section,user.getId());
        if(rows.isEmpty()) {
            if(jdbc.queryForObject("select count(*) from academic_artifact_previews where query_id=?",Long.class,query)>0)throw new IllegalArgumentException("Artifact preview belongs to a different section or user.");
            return Optional.empty();
        }
        var row=rows.getFirst();
        try{return Optional.of(new Preview((String)row.get("content_json"),List.of(json.readValue((String)row.get("artifacts_json"),Outcome[].class))));}catch(Exception e){throw new IllegalStateException("Stored artifact preview is invalid",e);}
    }
    /** No provider/rendering call: persist exactly the cached JSON and bytes, only into the bound section. */
    @Transactional
    public void save(UUID query,ResearchReportSection section,User user,Preview preview,boolean append) {
        var owned=jdbc.queryForList("select saved_at from academic_artifact_previews where query_id=? and project_id=? and section_id=? and created_by=? for update",query,section.getChapter().getReport().getProject().getId(),section.getId(),user.getId());
        if(owned.isEmpty())throw new IllegalArgumentException("Artifact preview does not belong to this section.");
        if(owned.getFirst().get("saved_at")!=null)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"This preview was already saved. Reload the section.");
        for(var result:preview.artifacts())if(result.status().equals("READY")&&result.node()!=null&&!result.node().isNull()) {
            var artifact=new ProjectEvidence();artifact.setId(result.id());artifact.setProject(section.getChapter().getReport().getProject());artifact.setWorkspace(artifact.getProject().getWorkspace());artifact.setReport(section.getChapter().getReport());artifact.setSection(section);artifact.setCreatedBy(user);
            artifact.setOriginalFilename(result.id()+ (result.type().equals("TABLE")?".json":".png"));artifact.setMimeType(result.type().equals("TABLE")?"application/json":"image/png");artifact.setEvidenceType(result.type().equals("TABLE")?EvidenceType.TABLE:result.type().equals("CHART")?EvidenceType.CHART:result.type().equals("IMAGE")?EvidenceType.FIGURE:result.type().equals("FLOWCHART")?EvidenceType.FLOWCHART:EvidenceType.DIAGRAM);
            artifact.setCaption(result.node().path("attrs").path("caption").asText(result.instruction()));artifact.setAltText(result.instruction());artifact.setSourceType(result.type().equals("IMAGE")?"GENERATED_ILLUSTRATION":"PROJECT_ARTIFACT");artifact.setGenerationSource("APPLICATION_COMMAND");artifact.setStructuredDefinition(write(result.provenance()));artifact.setMetadataJson(write(result.provenance()));artifact.setDisplayOrder((int)evidence.countByProjectId(artifact.getProject().getId())+1);
            if(!result.type().equals("TABLE")) {
                byte[] png=Base64.getDecoder().decode(result.node().path("attrs").path("src").asText().split(",",2)[1]);String key="projects/"+artifact.getProject().getId()+"/evidence/"+result.id()+"/artifact.png";
                var pending=objects.createPending(user.getId(),artifact.getWorkspace().getId(),artifact.getProject().getId(),StorageObjectCategory.IMAGE,key,artifact.getOriginalFilename(),artifact.getOriginalFilename(),"image/png",png.length,null);
                if(TransactionSynchronizationManager.isSynchronizationActive())TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){public void afterCompletion(int status){if(status!=STATUS_COMMITTED)try{storage.delete(key);}catch(RuntimeException e){org.slf4j.LoggerFactory.getLogger(SectionArtifactService.class).warn("Rolled-back artifact storage cleanup failed: {}",key,e);}}});
                var stored=storage.store(key,new ByteArrayInputStream(png),"image/png");artifact.setStorageObject(objects.markAvailable(pending.getId(),stored));artifact.setStorageKey(key);artifact.setFileSizeBytes(png.length);
            }
            evidence.saveAndFlush(artifact);
        }
        String content=preview.contentJson();if(append&&section.getContentJson()!=null){var existing=(ObjectNode)read(section.getContentJson());read(content).path("content").forEach(existing.withArray("content")::add);content=write(existing);}
        section.setContentJson(content);section.setContent(rich.documentJsonToMarkdown(content));section.setPlainText(rich.plainTextFromDocumentJson(content));
        jdbc.update("update academic_artifact_previews set saved_at=now() where query_id=?",query);
    }
    @Transactional
    public void bindClaims(UUID query,UUID section,UUID project,User user) {
        var cached=find(query,section,project,user);if(cached.isEmpty())return;
        for(var outcome:cached.get().artifacts())if(outcome.status().equals("READY")&&outcome.type().equals("TABLE"))for(var source:outcome.provenance().path("reviewedEvidence")) {
            UUID link=UUID.fromString(source.path("project_reference_id").asText());
            var current=projectReferences.findById(link).filter(p->p.getProject().getId().equals(project)&&p.isAvailableForCitation()&&p.getStatus()==com.researchassistant.reference.entity.ProjectReferenceStatus.ACTIVE&&!"EXCLUDED".equals(p.getRelevanceStatus())).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,"A table source is no longer permitted in this project."));
            UUID chunk=UUID.fromString(source.path("chunk_id").asText());
            var bindings=reportCitations.findAllBySectionIdOrderByCitationOrdinalAsc(section).stream()
                    .filter(binding->binding.getProjectReference()!=null&&binding.getProjectReference().getId().equals(current.getId())
                            &&binding.getChunk()!=null&&binding.getChunk().getId().equals(chunk)).toList();
            if(bindings.isEmpty())throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,"A reviewed table passage has no canonical citation binding.");
            String passage=source.path("text_snapshot").asText();
            for(var binding:bindings){String claim=Objects.toString(binding.getClaimText(),"");if(!claim.contains(passage))binding.setClaimText(claim.isBlank()?passage:claim+"\n"+passage);}
        }
    }
    private String citationLabel(AcademicProjectContext context,UUID section,UUID reference,int ordinal) {
        var link=projectReferences.findByProjectIdAndReferenceId(context.projectId(),reference).orElseThrow();
        String style=jdbc.queryForObject("select r.citation_style from research_reports r join research_report_chapters ch on ch.report_id=r.id join research_report_sections s on s.chapter_id=ch.id where s.id=? and r.project_id=?",String.class,section,context.projectId());
        var citationStyle=com.researchassistant.analysis.entity.CitationStyle.valueOf(style);var numeric=java.util.Set.of("IEEE","VANCOUVER","NUMERIC_APA").contains(style);
        var formatted=citationFormatter.format(link,citationStyle,numeric?com.researchassistant.reference.dto.ReferenceDtos.CitationContext.NUMERIC:com.researchassistant.reference.dto.ReferenceDtos.CitationContext.IN_TEXT_PARENTHETICAL,ordinal);return formatted.metadataComplete()?formatted.text():"";
    }
    private JsonNode row(List<String> values,boolean header,UUID reference,String label) {var row=json.createObjectNode().put("type","tableRow");var cells=row.putArray("content");for(int i=0;i<values.size();i++){var cell=cells.addObject().put("type",header?"tableHeader":"tableCell");var p=(ObjectNode)paragraph(values.get(i));if(reference!=null&&i==0)p.withArray("content").addObject().put("type","citation").putObject("attrs").put("referenceId",reference.toString()).put("label",label);cell.putArray("content").add(p);}return row;}
    private JsonNode paragraph(String value){var p=json.createObjectNode().put("type","paragraph");p.putArray("content").addObject().put("type","text").put("text",value);return p;}
    private JsonNode read(String value){try{return json.readTree(value);}catch(Exception e){throw new IllegalArgumentException("Invalid structured artifact data",e);}}
    private String write(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException(e);}}
}
