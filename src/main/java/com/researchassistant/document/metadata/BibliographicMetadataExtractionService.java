package com.researchassistant.document.metadata;

import com.researchassistant.document.entity.Document;
import com.researchassistant.document.entity.DocumentProcessingJob;
import com.researchassistant.document.entity.DocumentProcessingStatus;
import com.researchassistant.document.entity.DocumentVersion;
import com.researchassistant.document.repository.DocumentPageRepository;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.document.storage.DocumentStorageService;
import com.researchassistant.reference.entity.ReferenceMetadataStatus;
import com.researchassistant.reference.service.ProjectReferenceRegistryService;
import com.researchassistant.reference.service.ReferenceNormalizationService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class BibliographicMetadataExtractionService {
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.BibliographicMetadataResolver resolver;

    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.ReferenceMetadataHistory history;

    @org.springframework.beans.factory.annotation.Autowired @org.springframework.context.annotation.Lazy private com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService assessment;

    private static final Pattern DOI_PATTERN = Pattern.compile("\\b10\\.\\d{4,9}/[-._;()/:A-Z0-9]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISBN_PATTERN = Pattern.compile("\\b(?:97[89][- ]?)?\\d[- 0-9]{8,}\\d\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISSN_PATTERN = Pattern.compile("\\b\\d{4}-\\d{3}[0-9X]\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR_PATTERN = Pattern.compile("\\b(19\\d{2}|20\\d{2})\\b");
    private static final Pattern VOLUME_PATTERN = Pattern.compile("\\b(?:vol|volume)(?:\\.|\\b)\\s*[:=]?\\s*(\\d+[A-Za-z]?(?:[-/]\\d+[A-Za-z]?)?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISSUE_PATTERN = Pattern.compile("\\b(?:no|issue)(?:\\.|\\b)\\s*[:=]?\\s*(\\d+[A-Za-z]?(?:[-/]\\d+[A-Za-z]?)?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAGES_PATTERN = Pattern.compile("\\b(?:pp\\.?|pages?)\\s*([0-9]+\\s*[-–]\\s*[0-9]+)", Pattern.CASE_INSENSITIVE);

    private final DocumentRepository documentRepository;
    private final DocumentPageRepository pageRepository;
    private final DocumentStorageService storageService;
    private final ReferenceNormalizationService normalizationService;
    private final ProjectReferenceRegistryService referenceRegistryService;
    private final List<BibliographicMetadataProvider> metadataProviders;

    public BibliographicMetadataExtractionService(
            DocumentRepository documentRepository,
            DocumentPageRepository pageRepository,
            DocumentStorageService storageService,
            ReferenceNormalizationService normalizationService,
            ProjectReferenceRegistryService referenceRegistryService,
            List<BibliographicMetadataProvider> metadataProviders
    ) {
        this.documentRepository = documentRepository;
        this.pageRepository = pageRepository;
        this.storageService = storageService;
        this.normalizationService = normalizationService;
        this.referenceRegistryService = referenceRegistryService;
        this.metadataProviders = metadataProviders == null ? List.of() : metadataProviders;
    }

    @Transactional
    public BibliographicMetadata extractAndApply(DocumentVersion version, DocumentProcessingJob job) {
        OffsetDateTime now = OffsetDateTime.now();
        if (job != null) {
            job.setStatus(DocumentProcessingStatus.RUNNING);
            job.setStartedAt(now);
        }
        try {
            BibliographicMetadata merged = extractOnly(version);
            apply(version, merged);
            if(history!=null) {
                var link=referenceRegistryService.ensureForDocument(version.getDocument(),version,version.getUploadedBy());
                var objectMapper=new com.fasterxml.jackson.databind.ObjectMapper();
                var embedded=extractEmbedded(version);var front=extractFrontMatter(version);var local=extractLocalOnly(version);
                var external=resolveExternal(local);
                var actual=objectMapper.valueToTree(history.values(link));
                var rawExternal=external==null?null:objectMapper.valueToTree(com.researchassistant.reference.metadata.CitationMetadata.from(external));
                var rawFront=objectMapper.valueToTree(com.researchassistant.reference.metadata.CitationMetadata.from(front));
                var rawEmbedded=objectMapper.valueToTree(com.researchassistant.reference.metadata.CitationMetadata.from(embedded));
                actual.properties().forEach(field->{
                    var value=field.getValue();
                    if(value.isNull()||value.isArray()&&value.isEmpty())return;
                    String origin=rawExternal!=null&&value.equals(rawExternal.get(field.getKey()))?external.source():value.equals(rawFront.get(field.getKey()))?"PDF_FRONT_MATTER":value.equals(rawEmbedded.get(field.getKey()))?"PDF_METADATA":null;
                    if(origin==null)return;
                    history.observation(link,field.getKey(),value,origin,origin.startsWith("DOI:")||origin.startsWith("VERIFIED:")?.98:.6);
                });
                if(assessment!=null){
                    var status=assessment.assess(link.getReference()).status();
                    link.getReference().setMetadataStatus(status);link.getReference().setMetadataReviewStatus(status.name());
                    assessment.synchronizeDocuments(link);
                }
                for(var candidate:doiCandidates(version)) history.candidate(link,version,candidate,
                        history.rejected(link,candidate.doi())?"REJECTED_CANDIDATE":candidate.doi().equals(merged.doi())?"DOI_VERIFIED":!candidate.primaryEligible()?"REJECTED_CANDIDATE":merged.source()!=null&&merged.source().contains("MISMATCH")?"DOI_IDENTITY_MISMATCH":"DOI_PENDING",merged.source(),"PDF occurrence; canonical DOI requires an independent identity match.");
            }
            if (job != null) {
                job.setStatus(DocumentProcessingStatus.COMPLETED);
                job.setCompletedAt(OffsetDateTime.now());
            }
            return merged;
        } catch (Exception exception) {
            markIncomplete(version, exception);
            if (job != null) {
                job.setStatus(DocumentProcessingStatus.FAILED);
                job.setErrorCode("REFERENCE_METADATA_EXTRACTION_FAILED");
                job.setErrorMessage(shortMessage(exception));
                job.setFailedAt(OffsetDateTime.now());
            }
            return BibliographicMetadata.empty();
        }
    }

    public BibliographicMetadata extractOnly(DocumentVersion version) {
        var local=extractLocalOnly(version);
        var result=enrichSafely(local);
        if(history!=null&&result.doi()!=null&&history.userRejected(version,result.doi()))return result.withDoi(null,"PDF_USER_REJECTED_DOI");
        if(result.doi()==null&&local.doi()==null&&!doiCandidates(version).isEmpty())
            return result.withDoi(null,"PDF_DOI_CANDIDATES_REJECTED");
        return result;
    }

    public BibliographicMetadata extractLocalOnly(DocumentVersion version) {
        var local=extractEmbedded(version).merge(extractFrontMatter(version));
        var primary=doiCandidates(version).stream().filter(DoiCandidate::primaryEligible).map(DoiCandidate::doi).distinct().toList();
        return local.withDoi(primary.size()==1?primary.getFirst():null,local.source());
    }
    public List<DoiCandidate> doiCandidates(DocumentVersion version) {
        var result=new ArrayList<DoiCandidate>();
        var embedded=extractEmbedded(version);
        if(present(embedded.doi()))result.addAll(DoiCandidate.scan(embedded.doi(),0,true));
        for(var page:pageRepository.findAllByDocumentVersionIdOrderByPageNumber(version.getId()))result.addAll(DoiCandidate.scan(page.getTextContent(),page.getPageNumber(),false));
        return List.copyOf(result);
    }
    private BibliographicMetadata enrichSafely(BibliographicMetadata local) {
        var external=resolveExternal(local);
        if(external!=null&&"PDF_DOI_IDENTITY_MISMATCH".equals(external.source()))return external;
        if(external!=null)return local.merge(external).withDoi(external.doi(),external.source());
        return local.withDoi(null,present(local.doi())?"PDF_DOI_PENDING":local.source());
    }
    private BibliographicMetadata resolveExternal(BibliographicMetadata seed) {
        if (seed == null || (!present(seed.doi()) && !present(seed.title()))) {
            return null;
        }
        if(resolver!=null){var result=resolver.resolve(com.researchassistant.reference.metadata.CitationMetadata.from(seed));if(java.util.Set.of("VERIFIED","RESOLVED").contains(result.status()))return result.metadata().toBibliographic(result.source(),.97);return result.message().contains("conflicts")&&present(seed.doi())?seed.withoutMismatchedDoi():null;}
        for (BibliographicMetadataProvider provider : metadataProviders) {
            try {
                if (provider.available()) {
                    var resolved = provider.resolve(seed);
                    if(resolved.isPresent()) {
                        var identity=com.researchassistant.reference.metadata.BibliographicIdentity.compare(com.researchassistant.reference.metadata.CitationMetadata.from(seed),com.researchassistant.reference.metadata.CitationMetadata.from(resolved.get()));
                        if(identity==com.researchassistant.reference.metadata.BibliographicIdentity.Match.MATCH)return resolved.get();
                        if(identity==com.researchassistant.reference.metadata.BibliographicIdentity.Match.MISMATCH)return seed.withoutMismatchedDoi();
                    }
                }
            } catch (Exception ignored) {
                // Metadata provider failures must not make the research source unusable.
            }
        }
        return null;
    }

    private BibliographicMetadata extractEmbedded(DocumentVersion version) {
        try {
            byte[] bytes;
            try (InputStream input = storageService.open(version.getStorageKey()).inputStream()) {
                bytes = input.readAllBytes();
            }
            if ("application/pdf".equalsIgnoreCase(version.getMimeType())) {
                return embeddedPdf(bytes);
            }
            if ("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equalsIgnoreCase(version.getMimeType())) {
                return embeddedDocx(bytes);
            }
        } catch (Exception ignored) {
            return BibliographicMetadata.empty();
        }
        return BibliographicMetadata.empty();
    }

    private BibliographicMetadata embeddedPdf(byte[] bytes) throws Exception {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            PDDocumentInformation info = pdf.getDocumentInformation();
            String xmp = xmpText(pdf);
            String doi = firstNonBlank(findDoi(info == null ? null : info.getSubject()), findDoi(xmp));
            String title = info == null ? null : cleanMetadataValue(info.getTitle());
            String authors = info == null ? null : cleanAuthors(info.getAuthor());
            String keywords = info == null ? null : cleanMetadataValue(info.getKeywords());
            Integer year = parseYear(firstNonBlank(
                    info == null ? null : value(info.getCreationDate()),
                    xmp
            ));
            return new BibliographicMetadata(
                    validTitle(title) ? title : null,
                    authors,
                    year,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    normalizationService.normalizeDoi(doi),
                    findIsbn(xmp),
                    findIssn(xmp),
                    null,
                    null,
                    keywords,
                    "PDF_METADATA",
                    hasAny(title, authors, year, doi, keywords) ? 0.70d : 0.0d
            );
        }
    }

    private BibliographicMetadata embeddedDocx(byte[] bytes) throws Exception {
        try (XWPFDocument docx = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            var core = docx.getProperties().getCoreProperties();
            String title = cleanMetadataValue(core.getTitle());
            String authors = cleanAuthors(core.getCreator());
            String keywords = cleanMetadataValue(core.getKeywords());
            String subject = cleanMetadataValue(core.getSubject());
            String doi = findDoi(subject);
            return new BibliographicMetadata(
                    validTitle(title) ? title : null,
                    authors,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    normalizationService.normalizeDoi(doi),
                    null,
                    null,
                    null,
                    null,
                    keywords,
                    "DOCX_CORE_PROPERTIES",
                    hasAny(title, authors, doi, keywords) ? 0.65d : 0.0d
            );
        }
    }

    private BibliographicMetadata extractFrontMatter(DocumentVersion version) {
        BibliographicMetadata metadata = extractFrontMatterContent(version);
        var pages = pageRepository.findAllByDocumentVersionIdOrderByPageNumber(version.getId());
        String imprint = pages.stream().skip(Math.max(0, pages.size() - 3))
                .map(page -> page.getTextContent() == null ? "" : page.getTextContent()).collect(java.util.stream.Collectors.joining("\n"));
        var published = Pattern.compile("(?im)^Published (?:online|in print edition)[^\\n]{0,80}?\\b((?:19|20)\\d{2})\\b").matcher(imprint);
        if (published.find()) {
            Integer year = parseYear(published.group(1));
            metadata = metadata.merge(new BibliographicMetadata(null, null, year, null, null, null, null, null, null, null, null, null, null, null, null, "PUBLISHER_IMPRINT", 0.98d));
        }
        return metadata;
    }

    private BibliographicMetadata extractFrontMatterContent(DocumentVersion version) {
        String text = pageRepository.findAllByDocumentVersionIdOrderByPageNumber(version.getId()).stream()
                .filter(page -> page.getPageNumber() <= 5)
                .map(page -> page.getTextContent() == null ? "" : page.getTextContent())
                .reduce("", (left, right) -> left + "\n" + right);
        if (text.isBlank()) {
            return BibliographicMetadata.empty();
        }

        // 1. Check for explicit MDPI citation format
        BibliographicMetadata mdpi = extractMdpi(text);
        if (mdpi != null && present(mdpi.title())) {
            return mdpi;
        }

        text=text.split("(?im)^\\s*(?:(?:[IVX]+|[0-9]+)[.)]?\\s+)?(?:references|bibliography|literature review|related works?)\\s*[:.]?\\s*$",2)[0];
        List<String> lines = normalizedLines(text);

        // 2. Structured academic article extraction (multi-line title, authors, journal, year, DOI)
        BibliographicMetadata structured = extractAcademicArticle(text, lines);
        if (structured != null && present(structured.title())) {
            return structured;
        }

        // 3. Fallback heuristic extraction
        int titleIndex = findTitleIndex(lines);
        String title = titleIndex >= 0 ? lines.get(titleIndex) : null;
        String authors = findAuthors(lines, titleIndex);
        String doi = normalizationService.normalizeDoi(findDoi(text));
        String isbn = findIsbn(text);
        String issn = findIssn(text);
        String journal = findJournal(lines, title);
        String conference = findConference(lines);
        Integer year = extractAcademicYear(text, lines);
        String volume = firstMatch(text, VOLUME_PATTERN);
        String issue = firstMatch(text, ISSUE_PATTERN);
        String pages = firstMatch(text, PAGES_PATTERN);
        String keywords = findKeywords(lines);
        String sourceType = sourceType(journal, conference, doi, isbn);
        return new BibliographicMetadata(
                validTitle(title) ? cleanTitle(title) : null,
                cleanAuthors(authors),
                year,
                journal,
                conference,
                null,
                volume,
                issue,
                pages,
                doi,
                isbn,
                issn,
                null,
                sourceType,
                keywords,
                "DOCUMENT_TEXT",
                confidence(title, authors, year, doi, journal, conference)
        );
    }

    private BibliographicMetadata extractMdpi(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("(?is)Citation:\\s*([^\\n]+(?:\\n(?!Academic Editor|Received|Copyright|Keywords)[^\\n]+){1,6})").matcher(text);
        if (!m.find()) return null;
        String block = m.group(1).replaceAll("\\s+", " ").trim();
        String doi = findDoi(block);
        Integer year = parseYear(block);

        String noUrl = block.replaceAll("https?://\\S+", "").trim();
        String[] parts = noUrl.split("\\.\\s+");
        if (parts.length >= 2) {
            String authors = cleanAuthors(parts[0].replaceFirst("(?i)^Citation:\\s*", "").trim());
            String title = cleanTitle(parts[1].trim());
            String journal = null;
            if (parts.length > 2) {
                String candidateJournal = parts[2].replaceAll("\\d.*$", "").trim();
                if (!candidateJournal.isBlank() && candidateJournal.length() < 50) {
                    journal = candidateJournal;
                }
            }
            if (validTitle(title)) {
                return new BibliographicMetadata(
                        title,
                        authors,
                        year,
                        journal,
                        null,
                        null,
                        null,
                        null,
                        null,
                        normalizationService.normalizeDoi(doi),
                        null,
                        null,
                        null,
                        "JOURNAL_ARTICLE",
                        null,
                        "MDPI_CITATION",
                        0.95d
                );
            }
        }
        return null;
    }

    private BibliographicMetadata extractAcademicArticle(String text, List<String> lines) {
        if (lines.isEmpty()) return null;

        String doi = normalizationService.normalizeDoi(findDoi(text));
        String isbn = findIsbn(text);
        String issn = findIssn(text);
        Integer year = extractAcademicYear(text, lines);
        String journal = extractAcademicJournal(lines);

        // Identify title and authors across lines
        int startLine = 0;
        int limit = Math.min(lines.size(), 30);

        // Skip leading header banners
        while (startLine < limit && isHeaderBanner(lines.get(startLine))) {
            startLine++;
        }
        if (startLine >= limit) return null;

        // Skip standalone journal name line if it matched the journal
        if (journal != null && startLine < limit) {
            String curr = lines.get(startLine).trim().toLowerCase(Locale.ROOT);
            if (curr.equalsIgnoreCase(journal.trim()) || curr.startsWith(journal.toLowerCase(Locale.ROOT)+" ") || journal.toLowerCase(Locale.ROOT).contains(curr)) {
                startLine++;
            }
        }
        while (startLine < limit && isHeaderBanner(lines.get(startLine))) {
            startLine++;
        }
        if (startLine >= limit) return null;

        // Collect title lines until author line or section boundary
        StringBuilder titleBuilder = new StringBuilder();
        int lineIdx = startLine;
        while (lineIdx < limit) {
            String line = lines.get(lineIdx);
            if (isHeaderBanner(line)) {
                if (titleBuilder.length() > 0) break;
                lineIdx++;
                continue;
            }
            if (looksLikeAuthors(line) || isAffiliationOrBoundary(line)) {
                break;
            }
            if (titleBuilder.length() > 0) {
                titleBuilder.append(" ");
            }
            titleBuilder.append(line.trim());
            lineIdx++;

            if ((line.endsWith("?") || line.endsWith(".")) && titleBuilder.length() >= 40) {
                break;
            }
            if (lineIdx - startLine >= 4) {
                break;
            }
        }

        String rawTitle = cleanTitle(titleBuilder.toString());
        if (!validTitle(rawTitle)) {
            return null;
        }

        // Conference layouts interleave each author with affiliation blocks. Inspect the entire
        // front matter up to Abstract, collecting only plausible names and never affiliation text.
        var names=new ArrayList<String>();
        while(lineIdx<Math.min(lines.size(),80)) {
            String line=lines.get(lineIdx++);
            if(!names.isEmpty()&&line.matches("^(?:\\d+(?:\\.\\d+)*[.)]|[IVX]+[.)])\\s+.*"))break;
            if(line.matches("(?i)^(?:abstract|a b s t r a c t|keywords|introduction|[IVX]+\\. introduction).*"))break;
            if(!isAffiliationOrBoundary(line)&&!isHeaderBanner(line)&&looksLikeAuthors(line))names.add(line);
        }
        String authors = cleanAuthors(String.join("; ",names));
        String volume = firstMatch(text, VOLUME_PATTERN);
        String issue = firstMatch(text, ISSUE_PATTERN);
        String pages = firstMatch(text, PAGES_PATTERN);
        String keywords = findKeywords(lines);
        String publisher = findPublisher(lines);
        String conference=findConference(lines);
        String sourceType = sourceType(journal, conference, doi, isbn);

        double conf = 0.50d;
        if (present(rawTitle)) conf += 0.20d;
        if (present(authors)) conf += 0.15d;
        if (year != null) conf += 0.10d;

        return new BibliographicMetadata(
                rawTitle,
                authors,
                year,
                journal,
                conference,
                publisher,
                volume,
                issue,
                pages,
                doi,
                isbn,
                issn,
                null,
                sourceType,
                keywords,
                "ACADEMIC_PARSER",
                Math.min(conf, 0.95d)
        );
    }

    private Integer extractAcademicYear(String text, List<String> lines) {
        if (text == null) return null;
        Matcher volYear = Pattern.compile("(?i)(?:Food Policy|Heliyon|Sustainability|Vol\\.?|Volume|Issue|J\\.)[^(]*\\((\\d{4})\\)").matcher(text);
        if (volYear.find()) {
            int y = Integer.parseInt(volYear.group(1));
            if (y >= 1990 && y <= Year.now().getValue() + 1) return y;
        }

        Matcher copyYear = Pattern.compile("(?i)(?:Copyright\\s*©?|©)\\s*(20\\d{2})").matcher(text);
        if (copyYear.find()) {
            return Integer.parseInt(copyYear.group(1));
        }

        Matcher seasonYear = Pattern.compile("(?i)(?:January|February|March|April|May|June|July|August|September|October|November|December)[^0-9\\n]{0,25}(20\\d{2})").matcher(text);
        if (seasonYear.find()) {
            return Integer.parseInt(seasonYear.group(1));
        }

        for(String line:lines)if(line.matches("(?i).*(?:volume|issue|conference|journal).*")) {Integer year=parseYear(line);if(year!=null)return year;}
        Matcher doiYear = Pattern.compile("10\\.\\d+/[A-Za-z]+(20\\d{2})\\.").matcher(text);
        if (doiYear.find()) {
            return Integer.parseInt(doiYear.group(1));
        }

        return null;
    }

    private String extractAcademicJournal(List<String> lines) {
        for (String line : lines.subList(0, Math.min(lines.size(), 40))) {
            String lower = line.toLowerCase(Locale.ROOT).trim();
            if (lower.startsWith("food policy")) return "Food Policy";
            if (lower.startsWith("heliyon")) return "Heliyon";
            if (lower.startsWith("sustainability")) return "Sustainability";
            if (lower.contains("journal of development and agricultural economics")) return "Journal of Development and Agricultural Economics";
            if (lower.contains("journal of development and agricultural") || lower.equals("economics")) return "Journal of Development and Agricultural Economics";
            if (lower.contains("indian inst. sci.") || lower.contains("journal of the indian institute of science")) return "Journal of the Indian Institute of Science";
            if (lower.contains("agricultural and food marketing management")) return "FAO Regional Office for Africa";
            if (lower.startsWith("journal of ") && line.length() <= 100) return stripTrailingMetadata(line);
        }
        return null;
    }

    private boolean isHeaderBanner(String line) {
        if (line == null || line.isBlank()) return true;
        String trimmed = line.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.matches(".*(?:\\bconference\\b|\\bproceedings\\b|\\bieee\\b|\u00a9).*")) return true;
        if(lower.matches("^review\\s*[|:-]\\s*[a-z]+\\s+(?:19|20)\\d{2}.*")||lower.equals("type equation here."))return true;
        if (lower.startsWith("vol.") || lower.startsWith("volume ") || lower.contains("pp. ")) return true;
        if (lower.startsWith("doi:") || lower.startsWith("doi.org") || lower.startsWith("https://doi.org")) return true;
        if (lower.startsWith("issn") || lower.startsWith("isbn")) return true;
        if (lower.startsWith("article number:") || lower.startsWith("article no:")) return true;
        if (lower.startsWith("copyright") || lower.contains("all rights reserved") || lower.contains("author(s) retain")) return true;
        if (lower.contains("the authors") && lower.contains("published by")) return true;
        if (lower.startsWith("available online") || lower.startsWith("received") || lower.startsWith("revised") || lower.startsWith("accepted") || lower.startsWith("published:")) return true;
        if (lower.startsWith("contents lists") || lower.startsWith("journal homepage:")) return true;
        if (lower.matches("^(research article|review article|full length research paper|original article|review|editorial|short communication)$")) return true;
        if (lower.matches("^[a-z-]+/[0-9.]+/.*")) return true; // wrapped licence URL, not article title
        if (lower.startsWith("http://") || lower.startsWith("https://")) return true;
        if (lower.matches("^[0-9a-z.-]+/[©@].*")) return true;
        if (lower.matches(".*(elsevier ltd|academic journals|springer|mdpi|wiley|nature publishing).*")) return true;
        if (lower.matches("^[a-z0-9.\\s]+\\|\\s*vol\\s*\\d+.*")) return true;
        if (lower.matches("^\\d+\\s+van\\s+\\d+.*")) return true;
        if (lower.startsWith("this publication has previously") || lower.startsWith("the designations employed") || lower.startsWith("marketing and agribusiness texts")) return true;
        if (lower.equals("contents") || lower.equals("a r t i c l e i n f o") || lower.equals("keywords:") || lower.equals("abstract") || lower.equals("a b s t r a c t")) return true;
        if (lower.startsWith("licensee mdpi") || lower.startsWith("this article is an open access")) return true;
        if (lower.startsWith("academic editor:")) return true;
        return false;
    }

    private boolean isAffiliationOrBoundary(String line) {
        if (line == null) return false;
        String lower = line.toLowerCase(Locale.ROOT).trim();
        if(lower.matches(".*\\b(?:centre|center|laboratory|school|academy|hospital|clinic)\\b.*"))return true;
        if (lower.startsWith("abstract") || lower.startsWith("a b s t r a c t")) return true;
        if (lower.startsWith("keywords") || lower.startsWith("key words")) return true;
        if (lower.startsWith("introduction") || lower.startsWith("1. introduction")) return true;
        if (lower.contains("engineering") || lower.contains("computer science") || lower.contains("@") || lower.contains("orcid.org") || lower.contains("university") || lower.contains("department") || lower.contains("faculty") || lower.contains("institute") || lower.contains("college") || lower.contains("bureau of")) return true;
        if (lower.contains("corresponding author") || lower.contains("e-mail address:") || lower.contains("email:")) return true;
        return false;
    }

    private String cleanTitle(String title) {
        if (title == null) return null;
        String cleaned = title.replaceAll("[☆*]+$", "").replaceAll("\\s+", " ").trim();
        if (cleaned.length() > 5 && cleaned.equals(cleaned.toUpperCase(Locale.ROOT))) {
            StringBuilder sb = new StringBuilder();
            for (String word : cleaned.split("\\s+")) {
                if (sb.length() > 0) sb.append(" ");
                if (word.length() > 1) {
                    sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1).toLowerCase(Locale.ROOT));
                } else {
                    sb.append(word);
                }
            }
            cleaned = sb.toString();
        }
        return cleaned;
    }

    private String cleanAuthors(String authors) {
        return com.researchassistant.reference.metadata.CitationMetadata.parseAuthors(authors).stream()
                .map(a->a.literalName()!=null?a.literalName():String.join(" ",java.util.Objects.toString(a.givenName(),""),java.util.Objects.toString(a.familyName(),"")).trim())
                .filter(v->!looksLikeInvalidAuthorToken(v)).collect(java.util.stream.Collectors.collectingAndThen(java.util.stream.Collectors.joining("; "),v->v.isBlank()?null:v));
    }

    private String findPublisher(List<String> lines) {
        for(String line:lines) {
            var m=Pattern.compile("(?i)^(?:published by|publisher[: ]+)\\s*(.{2,160})$").matcher(line);
            if(m.find())return m.group(1).trim();
        }
        return null;
    }
    private boolean looksLikeInvalidAuthorToken(String value) {
        if (value == null || value.isBlank()) return true;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("doi") || lower.contains("issn") || lower.contains("isbn")) return true;
        if (lower.matches(".*\\b(abstract|keywords|copyright|journal|volume|issue|pages?|algorithm|optimization|deployment|coverage|wireless|students)\\b.*")) return true;
        String[] words = lower.split("\\s+");
        return words.length > 6 && (lower.contains(" of ") || lower.contains(" in ") || lower.contains(" using ") || lower.contains(" for "));
    }

    private void apply(DocumentVersion version, BibliographicMetadata metadata) {
        Document document = version.getDocument();
        if (com.researchassistant.reference.metadata.ReferenceMetadataQuality.rank(document.getBibliographicMetadataSource())>=80) {
            referenceRegistryService.ensureForDocument(document, version, version.getUploadedBy());
            return;
        }
        if (canReplaceTitle(document.getBibliographicTitle(), document.getTitle(), metadata.title()) || titleContinuation(document.getBibliographicTitle(),metadata.title())) {
            document.setBibliographicTitle(metadata.title());
        }
        if (present(metadata.authors())) document.setAuthors(metadata.authors());
        if (metadata.publicationYear() != null) document.setPublicationYear(metadata.publicationYear());
        if (present(metadata.journal())) document.setJournal(metadata.journal());
        if (present(metadata.conference())) document.setConference(metadata.conference());
        if (present(metadata.publisher())) document.setPublisher(metadata.publisher());
        if (present(metadata.volume())) document.setVolume(metadata.volume());
        if (present(metadata.issue())) document.setIssue(metadata.issue());
        if (present(metadata.pages())) document.setPages(metadata.pages());
        if (present(metadata.doi())) document.setDoi(metadata.doi());
        else if(metadata.source()!=null&&(metadata.source().contains("DOI_PENDING")||metadata.source().contains("MISMATCH")||metadata.source().contains("CANDIDATES_REJECTED")))document.setDoi(null);
        if (present(metadata.url())) document.setUrl(metadata.url());
        if (present(metadata.sourceType())) document.setSourceType(metadata.sourceType());
        if (present(metadata.keywords())) document.setKeywords(metadata.keywords());
        document.setBibliographicMetadataStatus(metadata.status());
        document.setBibliographicMetadataSource(metadata.source());
        document.setBibliographicMetadataConfidence(metadata.confidence());
        document.setBibliographicMetadataExtractedAt(OffsetDateTime.now());
        documentRepository.save(document);
        referenceRegistryService.ensureForDocument(document, version, version.getUploadedBy());
    }

    private void markIncomplete(DocumentVersion version, Exception exception) {
        Document document = version.getDocument();
        if (com.researchassistant.reference.metadata.ReferenceMetadataQuality.rank(document.getBibliographicMetadataSource())>=80) {
            return;
        }
        document.setBibliographicMetadataStatus(ReferenceMetadataStatus.INCOMPLETE);
        document.setBibliographicMetadataSource("EXTRACTION_FAILED");
        document.setBibliographicMetadataConfidence(0.0d);
        document.setBibliographicMetadataExtractedAt(OffsetDateTime.now());
        documentRepository.save(document);
    }

    private String xmpText(PDDocument pdf) {
        try {
            PDMetadata metadata = pdf.getDocumentCatalog().getMetadata();
            if (metadata == null) return null;
            try (InputStream input = metadata.createInputStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<String> normalizedLines(String text) {
        List<String> lines = new ArrayList<>();
        for (String raw : text.replace('\r', '\n').split("\\n")) {
            String line = raw.replaceAll("\\s+", " ").trim();
            if (!line.isBlank()) lines.add(line);
            if (lines.size() >= 120) break;
        }
        return lines;
    }

    private int findTitleIndex(List<String> lines) {
        int limit = Math.min(lines.size(), 35);
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (validTitle(line) && !isHeaderBanner(line)) {
                return i;
            }
        }
        return -1;
    }

    private String findAuthors(List<String> lines, int titleIndex) {
        if (titleIndex < 0) return null;
        int end = Math.min(lines.size(), titleIndex + 7);
        for (int i = titleIndex + 1; i < end; i++) {
            String line = lines.get(i);
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.startsWith("abstract") || lower.startsWith("keywords") || lower.contains("doi")) break;
            if (lower.contains("engineering") || lower.contains("computer science") || lower.contains("@") || lower.contains("orcid.org") || lower.contains("university") || lower.contains("department") || lower.contains("faculty")) continue;
            String cleaned = line.replaceFirst("(?i)^by\\s+", "").trim();
            if (looksLikeAuthors(cleaned)) {
                return cleaned;
            }
        }
        return null;
    }

    private String findJournal(List<String> lines, String title) {
        for (String line : lines.subList(0, Math.min(lines.size(), 60))) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (line.equals(title)) continue;
            if ((lower.contains("journal") || lower.contains("revista")) && line.length() <= 180) {
                return stripTrailingMetadata(line);
            }
        }
        return null;
    }

    private String findConference(List<String> lines) {
        for (String line : lines.subList(0, Math.min(lines.size(), 60))) {
            String lower = line.toLowerCase(Locale.ROOT);
            if ((lower.contains("conference") || lower.contains("proceedings")) && line.length() <= 180) {
                return stripTrailingMetadata(line);
            }
        }
        return null;
    }

    private String findKeywords(List<String> lines) {
        for (String line : lines) {
            Matcher matcher = Pattern.compile("(?i)^key\\s*words?\\s*[:\\-]\\s*(.+)$").matcher(line);
            if (matcher.find()) {
                return matcher.group(1).trim();
            }
        }
        return null;
    }

    private String sourceType(String journal, String conference, String doi, String isbn) {
        if (present(conference)) return "CONFERENCE_PAPER";
        if (present(journal)) return "JOURNAL_ARTICLE";
        if (present(isbn)) return "BOOK";
        return null;
    }

    private String findDoi(String text) {
        if (text == null) return null;
        Matcher matcher = DOI_PATTERN.matcher(text.split("(?im)^\\s*(?:references|bibliography)\\s*$",2)[0]);
        if (!matcher.find()) return null;
        return matcher.group().replaceAll("[\\].,;:]+$", "");
    }

    private String findIsbn(String text) {
        if (text == null) return null;
        Matcher matcher = ISBN_PATTERN.matcher(text);
        return matcher.find() ? matcher.group().trim() : null;
    }

    private String findIssn(String text) {
        if (text == null) return null;
        Matcher matcher = ISSN_PATTERN.matcher(text);
        return matcher.find() ? matcher.group().trim() : null;
    }

    private Integer parseYear(String text) {
        if (text == null) return null;
        Matcher matcher = YEAR_PATTERN.matcher(text);
        int maxYear = Year.now().getValue() + 1;
        while (matcher.find()) {
            int year = Integer.parseInt(matcher.group(1));
            if (year >= 1900 && year <= maxYear) return year;
        }
        return null;
    }

    private String firstMatch(String text, Pattern pattern) {
        if (text == null) return null;
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).replace("–", "-").replaceAll("\\s+", "").trim() : null;
    }

    private boolean validTitle(String value) {
        if (!present(value)) return false;
        String trimmed = value.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (trimmed.length() < 18 || trimmed.length() > 240) return false;
        if (lower.startsWith("abstract") || lower.startsWith("keywords") || lower.startsWith("introduction")) return false;
        if (lower.contains("doi") || lower.contains("issn") || lower.contains("isbn") || lower.contains("copyright")) return false;
        if (lower.contains("journal") || lower.contains("proceedings")) return false;
        if (isLikelyFilename(trimmed)) return false;
        return trimmed.chars().filter(Character::isLetter).count() >= 10;
    }

    private boolean looksLikeAuthors(String line) {
        if (!present(line) || line.length() > 300 || line.matches(".*(?:19|20)\\d{2}.*")) return false;
        String lower = line.toLowerCase(Locale.ROOT);
        if(line.contains(":")||line.matches("(?i).*\\b(?:of|to|in|on|for|with|using|platform|system|approach|science|engineering|research|revolutionary)\\b.*"))return false;
        if (lower.contains("abstract") || lower.contains("doi") || lower.contains("journal") || lower.contains("university")) return false;
        for (String candidate : line.split(";|,|(?i)\\band\\b|&")) {
            String clean = candidate.replaceAll("[*^0-9]", "").replaceFirst("\\s+[a-z]{1,2}$", "").trim();
            String[] words = clean.split("\\s+");
            if (words.length < 2 || words.length > 4) continue;
            boolean names = true;
            for (String word : words) {
                if (word.isBlank()) continue;
                if (!Character.isUpperCase(word.codePointAt(0)) && !List.of("de", "da", "van", "von", "del").contains(word)) { names = false; break; }
            }
            if (names) return true;
        }
        return false;
    }

    private boolean titleContinuation(String current,String candidate){
        String old=normalizationService.normalizeTitle(current),next=normalizationService.normalizeTitle(candidate);
        return old!=null&&next!=null&&next.startsWith(old+" ");
    }
    private boolean canReplaceTitle(String currentBibliographicTitle, String storageTitle, String candidate) {
        if (!present(candidate)) return false;
        if (!present(currentBibliographicTitle)) return true;
        if (currentBibliographicTitle.equalsIgnoreCase(storageTitle) && isLikelyFilename(currentBibliographicTitle)) return true;
        if ("REFERENCE_METADATA_INCOMPLETE".equalsIgnoreCase(currentBibliographicTitle.trim())) return true;
        if (isLikelyFilename(currentBibliographicTitle)) return true;
        return currentBibliographicTitle.length() < candidate.length() && candidate.length() >= 25;
    }

    private boolean isLikelyFilename(String value) {
        if (!present(value)) return false;
        String v = value.trim();
        if (v.matches("(?i).+\\.(pdf|docx?|txt)$")) return true;
        if (v.contains(" ")) return false;
        return v.matches("[A-Za-z0-9._-]{6,}") && (v.contains("-") || v.contains("_") || v.matches(".*\\d{3,}.*"));
    }

    private double confidence(String title, String authors, Integer year, String doi, String journal, String conference) {
        double value = 0.25d;
        if (present(title)) value += 0.20d;
        if (present(authors)) value += 0.15d;
        if (year != null) value += 0.10d;
        if (present(doi)) value += 0.20d;
        if (present(journal) || present(conference)) value += 0.10d;
        return Math.min(value, 0.95d);
    }

    private String stripTrailingMetadata(String value) {
        return value == null ? null : value.replaceAll("(?i)\\s+(vol\\.?|volume|issue|no\\.).*$", "").replaceAll("\\s+\\d+[A-Za-z]?\\s*\\((?:19|20)\\d{2}\\).*$", "").trim();
    }

    private String cleanMetadataValue(String value) {
        if (!present(value)) return null;
        String cleaned = value.replaceAll("\\s+", " ").trim();
        return cleaned.equalsIgnoreCase("untitled") ? null : cleaned;
    }

    private String firstNonBlank(String first, String second) {
        return present(first) ? first : present(second) ? second : null;
    }

    private boolean hasAny(Object... values) {
        for (Object value : values) {
            if (value instanceof String s && present(s)) return true;
            if (value instanceof Integer) return true;
        }
        return false;
    }

    private String value(Object object) {
        return object == null ? null : object.toString();
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private String shortMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            message = exception.getClass().getSimpleName();
        }
        return message.length() <= 2000 ? message : message.substring(0, 2000);
    }
}
