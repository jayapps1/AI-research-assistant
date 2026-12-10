package com.researchassistant.reference;

import com.researchassistant.reference.metadata.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.service.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class ReferenceMetadataQualityTests {
    CitationMetadata values(String title,String authors,Integer year) {
        return new CitationMetadata(ReferenceType.REPORT,title,CitationMetadata.parseAuthors(authors),year,null,"Research Press",null,null,null,null,null);
    }
    @Test void validPdfRemainsUnconfirmedAndMissingMetadataIsNotCitationReady() {
        var valid=ReferenceMetadataQuality.assess(values("Research methods for local markets","Mensah, Ama",2024),"PDF_EXTRACTION",.99,Map.of());
        assertThat(valid.status()).isEqualTo(ReferenceMetadataStatus.NEEDS_REVIEW);assertThat(valid.citationReady()).isFalse();
        assertThat(ReferenceMetadataQuality.assess(values("Research methods",null,null),"PDF_EXTRACTION",0,Map.of()).status()).isEqualTo(ReferenceMetadataStatus.INCOMPLETE);
    }
    @Test void pageBannersCannotBecomeVerifiedTitlesOrLockARepairableSourceIdentity() {
        for(String title:List.of("Available online 8 July 2024","Contents lists available at a publisher","Microsoft Word - Untitled draft","REVIEW | March 2018"))assertThat(ReferenceMetadataQuality.assess(values(title,"Mensah, Ama",2024),"DOI:Crossref",1,Map.of()).citationReady()).as(title).isFalse();
    }
    @Test void malformedMetadataCannotBecomeVerifiedEvenFromTrustedSource() {
        for(var m:List.of(values("Agricultural and Food Marketing Management","AGRICULTURAL; FOOD; MANAGEMENT, M.; Crawford, I.",2006),
                values("Inclusive Business Models","groups & produce",2015),values("Digital Tools and Agricultural Market Transformation in Africa","tools",2023),
                values("Agricultural Value Chain Finance","Author Unknown",2026),values("Logistics and Supply Chains in Agriculture and Food","LOGISTICS; SUPPLY; CHAINS",2012),values("Research study.pdf","Unknown Author",2020),values("Research study","Mensah, Ama",2999))) {
            var result=ReferenceMetadataQuality.assess(m,"RIS",1,Map.of());assertThat(result.citationReady()).as(m.title()).isFalse();assertThat(result.issues()).isNotEmpty();
        }
    }
    @Test void identifierAndPublicationFieldsAreValidatedAndOriginsHavePrecedence() {
        assertThat(ReferenceMetadataQuality.normalizeDoi(" https://DX.doi.org/10.1000/ABC ")).isEqualTo("10.1000/abc");
        var m=new CitationMetadata(ReferenceType.JOURNAL_ARTICLE,"A sound research title",CitationMetadata.parseAuthors("Mensah, Ama"),2024,"We found the results were significant",null,null,null,"30-2","broken","javascript:alert(1)");
        assertThat(ReferenceMetadataQuality.assess(m,"DOI",1,Map.of()).status()).isEqualTo(ReferenceMetadataStatus.INVALID);
        assertThat(ReferenceMetadataQuality.assess(values("Research methods","Mensah, Ama",2024),"RIS",1,Map.of()).status()).isEqualTo(ReferenceMetadataStatus.RESOLVED);
        assertThat(ReferenceMetadataQuality.assess(values("Research methods","Mensah, Ama",2024),"USER_CONFIRMED",1,Map.of()).status()).isEqualTo(ReferenceMetadataStatus.RESOLVED);
        assertThat(ReferenceMetadataQuality.rank("USER_CONFIRMED")).isGreaterThan(ReferenceMetadataQuality.rank("DOI:CROSSREF"));
        assertThat(ReferenceMetadataQuality.rank("PDF+CROSSREF")).isLessThan(ReferenceMetadataQuality.rank("RIS"));
    }
    @Test void endnoteXmlAndTaggedPreserveAuthorsAndPublicationDetails() {
        var parser=new ReferenceInteroperabilityService(new ReferenceNormalizationService());
        var xml=parser.parse(ReferenceImportFormat.ENDNOTE_XML,"<xml><records><record><ref-type name=\"Journal Article\">17</ref-type><contributors><authors><author>Mensah, Ama</author></authors></contributors><titles><title>Research methods</title><secondary-title>Methods Journal</secondary-title></titles><dates><year>2024</year></dates><volume>3</volume><number>2</number><pages>4-8</pages><electronic-resource-num>10.1000/test</electronic-resource-num></record></records></xml>").getFirst();
        assertThat(xml.authors()).hasSize(1);assertThat(xml.volume()).isEqualTo("3");assertThat(xml.issue()).isEqualTo("2");assertThat(xml.publicationYear()).isEqualTo(2024);
        var tagged=parser.parse(ReferenceImportFormat.ENDNOTE_TAGGED,"%0 Journal Article\n%A Mensah, Ama\n%T Research methods\n%D 2024\n%J Methods Journal\n%V 3\n%N 2\n%P 4-8\n%R 10.1000/test").getFirst();
        assertThat(tagged.authors()).hasSize(1);assertThat(tagged.title()).isEqualTo(xml.title());assertThat(tagged.doi()).isEqualTo(xml.doi());
        assertThatThrownBy(()->parser.parse(ReferenceImportFormat.ENDNOTE_XML,"<!DOCTYPE x [<!ENTITY xxe SYSTEM 'file:///not-readable'>]><xml>&xxe;</xml>")).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void bibtexKeepsBracedCorporateAuthorsTogetherAndRisRecognizesOrganizations() {
        var parser=new ReferenceInteroperabilityService(new ReferenceNormalizationService());
        var record=parser.parse(ReferenceImportFormat.BIBTEX,"@book{x, title={Research methods}, author={{Food and Agriculture Organization} and Mensah, Ama}, year={2024}, publisher={Research Press}}").getFirst();
        assertThat(record.authors()).hasSize(2);assertThat(record.authors().getFirst().literalName()).isEqualTo("Food and Agriculture Organization");assertThat(record.authors().getFirst().corporateAuthor()).isTrue();
        var ris=parser.parse(ReferenceImportFormat.RIS,"TY  - RPRT\nTI  - Research methods\nAU  - Food and Agriculture Organization\nPY  - 2024\nER  - ").getFirst();
        assertThat(ris.authors().getFirst().literalName()).isEqualTo("Food and Agriculture Organization");
    }

}
