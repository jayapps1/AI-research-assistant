package com.researchassistant.reference.service;
/** Shared by lexical, vector and scope queries. Aliases d/dv name the actual document/version. */
public final class ReferenceSourcePolicy {
 private ReferenceSourcePolicy(){}
 public static final String VERSION_GUARD="""
   and (not exists (select 1 from reference_source_links vl where vl.document_id=d.id and vl.document_version_id is not null)
        or exists (select 1 from reference_source_links vl where vl.document_id=d.id and vl.document_version_id=dv.id))
   """;
}
