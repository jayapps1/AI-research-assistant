package com.researchassistant.reference.service;

import com.researchassistant.analysis.entity.CitationStyle;
import com.researchassistant.cache.AppCacheNames;
import com.researchassistant.reference.dto.ReferenceDtos.CitationContext;
import com.researchassistant.reference.dto.ReferenceDtos.FormattedCitation;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.ReferenceAuthorRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

@Service
public class CitationFormattingService {
    private final ReferenceAuthorRepository authorRepository;
    private com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService assessmentService;

    @org.springframework.beans.factory.annotation.Autowired
    public CitationFormattingService(ReferenceAuthorRepository authors,com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata) {
        this(authors);this.assessmentService=metadata;
    }

    public CitationFormattingService(ReferenceAuthorRepository authorRepository) {
        this.authorRepository = authorRepository;
    }

    public FormattedCitation format(ProjectReference link,CitationStyle style,CitationContext context,Integer number) {
        if(assessmentService!=null) {
            var assessment=assessmentService.assess(link);
            if(!assessment.citationReady())return new FormattedCitation("",assessment.issues().stream().map(com.researchassistant.reference.metadata.ReferenceMetadataQuality.Issue::message).toList(),false);
        }
        return format(link.getReference(),style,context,number);
    }
    @Cacheable(cacheNames = AppCacheNames.FORMATTED_CITATIONS,
            key = "#reference.id + ':' + #reference.updatedAt + ':' + #style + ':' + #context + ':' + (#citationNumber == null ? 'none' : #citationNumber)")
    public FormattedCitation format(ReferenceEntry reference, CitationStyle style, CitationContext context, Integer citationNumber) {
        List<ReferenceAuthor> authors = authorRepository.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(reference.getId(), AuthorRole.AUTHOR);
        List<String> warnings = warnings(reference, authors);
        var assessment=assessmentService==null?com.researchassistant.reference.metadata.ReferenceMetadataQuality.assess(
                com.researchassistant.reference.metadata.CitationMetadata.from(reference,authors),reference.getMetadataSource()==null&&reference.getOrigin()==com.researchassistant.common.enums.ContentOrigin.USER?"USER_CONFIRMED":reference.getMetadataSource(),0,java.util.Map.of()):assessmentService.assess(reference);
        assessment.issues().stream().map(com.researchassistant.reference.metadata.ReferenceMetadataQuality.Issue::message).filter(w->!warnings.contains(w)).forEach(warnings::add);
        String text;
        boolean incomplete = !warnings.isEmpty()
                || reference.getMetadataStatus() == ReferenceMetadataStatus.INCOMPLETE
                || looksLikeFilenameTitle(reference.getTitle());
        incomplete=incomplete||!assessment.citationReady();
        if(incomplete)return new FormattedCitation("",List.copyOf(warnings),false);
        if (style == CitationStyle.NUMERIC_APA) {
            if (context == CitationContext.REFERENCE_LIST) {
                text = "[" + (citationNumber == null ? "?" : citationNumber) + "] " + authorYearReference(reference, authors, style, incomplete);
            } else {
                text = "[" + (citationNumber == null ? "?" : citationNumber) + "]";
            }
        } else if (context == CitationContext.NUMERIC || style == CitationStyle.IEEE || style == CitationStyle.VANCOUVER) {
            text = context == CitationContext.REFERENCE_LIST ? numericReference(reference, authors, citationNumber, style) : "[" + (citationNumber == null ? "?" : citationNumber) + "]";
        } else if (context == CitationContext.REFERENCE_LIST) {
            text = authorYearReference(reference, authors, style, incomplete);
        } else if (incomplete) {
            text = "REFERENCE_METADATA_INCOMPLETE";
        } else {
            String author = shortAuthor(authors, style, context);
            String year = reference.getPublicationYear() == null ? "n.d." : reference.getPublicationYear().toString();
            if (style == CitationStyle.MLA_9) {
                text = context == CitationContext.IN_TEXT_NARRATIVE ? author : "(" + author + ")";
            } else {
                text = context == CitationContext.IN_TEXT_NARRATIVE ? author + " (" + year + ")" : "(" + author + ", " + year + ")";
            }
        }
        return new FormattedCitation(text, warnings, !incomplete);
    }

    private String authorYearReference(ReferenceEntry ref, List<ReferenceAuthor> authors, CitationStyle style, boolean incomplete) {
        String a = referenceListAuthors(authors, style);
        String y = ref.getPublicationYear() == null ? "n.d." : ref.getPublicationYear().toString();
        String title = cleanTitleForOutput(ref.getTitle());
        StringBuilder b = new StringBuilder();
        b.append(a).append(" (").append(y).append("). ");
        if (title == null) {
            b.append("[Title unavailable].");
        } else {
            b.append(title).append(".");
        }

        ReferenceType type = ref.getType() == null ? ReferenceType.OTHER : ref.getType();
        if (type == ReferenceType.JOURNAL_ARTICLE) {
            appendJournalDetails(b, ref);
        } else if (type == ReferenceType.BOOK) {
            appendSentencePart(b, ref.getPublisher());
        } else if (type == ReferenceType.BOOK_CHAPTER) {
            if (!blank(ref.getContainerTitle())) {
                b.append(" In ").append(ref.getContainerTitle().trim());
                if (!blank(ref.getPages())) b.append(" (pp. ").append(normalizePages(ref.getPages())).append(")");
                b.append(".");
            }
            appendSentencePart(b, ref.getPublisher());
        } else if (type == ReferenceType.CONFERENCE_PAPER) {
            appendSentencePart(b, firstNonBlank(ref.getConferenceName(), ref.getContainerTitle()));
            appendSentencePart(b, ref.getPublisher());
        } else if (type == ReferenceType.REPORT || type == ReferenceType.THESIS || type == ReferenceType.STANDARD) {
            appendSentencePart(b, firstNonBlank(ref.getInstitution(), ref.getPublisher()));
        } else if (type == ReferenceType.WEB_PAGE) {
            appendSentencePart(b, ref.getContainerTitle());
        } else {
            if (!blank(ref.getContainerTitle())) appendSentencePart(b, ref.getContainerTitle());
            if (!blank(ref.getPublisher())) appendSentencePart(b, ref.getPublisher());
        }
        String doiUrl = canonicalDoiUrl(ref);
        if (doiUrl != null) b.append(" ").append(doiUrl);
        else if (!blank(ref.getUrl())) b.append(" ").append(ref.getUrl().trim());
        return b.toString().replaceAll("\\s+([.,)])", "$1").replaceAll("\\s{2,}", " ").trim();
    }

    private String numericReference(ReferenceEntry ref, List<ReferenceAuthor> authors, Integer number, CitationStyle style) {
        StringJoiner joiner = new StringJoiner(", ");
        for (ReferenceAuthor author : authors) joiner.add(displayShort(author));
        String prefix = "[" + (number == null ? "?" : number) + "] ";
        String title = cleanTitleForOutput(ref.getTitle());
        return prefix + (authors.isEmpty() ? "[Unknown author]" : joiner)
                + (title == null ? ", [Title unavailable]" : ", \"" + title + "\"")
                + (ref.getContainerTitle() == null ? "" : ", " + ref.getContainerTitle())
                + (ref.getPublicationYear() == null ? "" : ", " + ref.getPublicationYear()) + ".";
    }

    private String shortAuthor(List<ReferenceAuthor> authors, CitationStyle style, CitationContext context) {
        if (authors.isEmpty()) return "Unknown author";
        if (authors.size() == 1) return displayShort(authors.getFirst());
        if (authors.size() == 2) {
            String separator = context == CitationContext.IN_TEXT_NARRATIVE
                    || style == CitationStyle.HARVARD
                    || style == CitationStyle.CHICAGO_AUTHOR_DATE
                    ? " and "
                    : " & ";
            return displayShort(authors.get(0)) + separator + displayShort(authors.get(1));
        }
        return displayShort(authors.getFirst()) + " et al.";
    }

    private String referenceListAuthors(List<ReferenceAuthor> authors, CitationStyle style) {
        if (authors.isEmpty()) return "Unknown author";
        List<String> names = authors.stream().map(this::displayName).filter(v -> !v.isBlank()).toList();
        if (names.isEmpty()) return "Unknown author";
        if (names.size() == 1) return names.getFirst();
        if (names.size() == 2) return names.get(0) + ", & " + names.get(1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) out.append(", ");
            if (i == names.size() - 1) out.append("& ");
            out.append(names.get(i));
        }
        return out.toString();
    }

    private String displayShort(ReferenceAuthor author) {
        if (author.isCorporateAuthor() && !blank(author.getLiteralName())) return author.getLiteralName().trim();
        if (!blank(author.getLiteralName()) && blank(author.getFamilyName())) return author.getLiteralName().trim();
        return author.getFamilyName() == null ? "Unknown author" : author.getFamilyName();
    }

    private String displayName(ReferenceAuthor author) {
        if (author.isCorporateAuthor() && !blank(author.getLiteralName())) return author.getLiteralName().trim();
        if (!blank(author.getLiteralName()) && blank(author.getFamilyName())) return author.getLiteralName().trim();
        if (author.getFamilyName() == null) return author.getGivenName() == null ? "Unknown author" : author.getGivenName();
        String initials = initials(author.getGivenName(), author.getMiddleName());
        String suffix = blank(author.getSuffix()) ? "" : ", " + author.getSuffix().trim();
        return initials.isBlank() ? author.getFamilyName() + suffix : author.getFamilyName() + ", " + initials + suffix;
    }

    private List<String> warnings(ReferenceEntry ref, List<ReferenceAuthor> authors) {
        List<String> warnings = new ArrayList<>();
        if (authors.isEmpty()) warnings.add("Missing author.");
        else if (authors.stream().anyMatch(this::looksMalformedAuthor)) warnings.add("Missing or invalid author.");
        if (ref.getPublicationYear() == null) warnings.add("Missing publication year.");
        if (cleanTitleForOutput(ref.getTitle()) == null) warnings.add("Missing title.");
        if (looksLikeFilenameTitle(ref.getTitle())) warnings.add("Reference title appears to be a filename or internal placeholder.");
        if (ref.getType() == ReferenceType.JOURNAL_ARTICLE && (blank(ref.getContainerTitle()) || "Source details pending".equalsIgnoreCase(ref.getContainerTitle()))) warnings.add("Missing journal/container title.");
        return warnings;
    }

    private void appendJournalDetails(StringBuilder b, ReferenceEntry ref) {
        if (blank(ref.getContainerTitle())) return;
        b.append(" ").append(ref.getContainerTitle().trim());
        if (!blank(ref.getVolume())) {
            b.append(", ").append(ref.getVolume().trim());
            if (!blank(ref.getIssue())) b.append("(").append(ref.getIssue().trim()).append(")");
            if (!blank(ref.getPages())) b.append(", ").append(normalizePages(ref.getPages()));
        } else if (!blank(ref.getPages())) {
            b.append(", ").append(normalizePages(ref.getPages()));
        }
        b.append(".");
    }

    private void appendSentencePart(StringBuilder b, String value) {
        if (!blank(value)) b.append(" ").append(value.trim()).append(".");
    }

    private String initials(String givenName, String middleName) {
        String combined = ((givenName == null ? "" : givenName) + " " + (middleName == null ? "" : middleName)).trim();
        if (combined.isBlank()) return "";
        List<String> values = new ArrayList<>();
        for (String part : combined.split("\\s+")) {
            String clean = part.replaceAll("[^\\p{L}-]", "");
            if (clean.isBlank()) continue;
            if (clean.length() == 1) {
                values.add(clean.toUpperCase(Locale.ROOT) + ".");
            } else if (clean.contains("-")) {
                StringBuilder hyphen = new StringBuilder();
                for (String segment : clean.split("-")) {
                    if (segment.isBlank()) continue;
                    if (!hyphen.isEmpty()) hyphen.append("-");
                    hyphen.append(segment.substring(0, 1).toUpperCase(Locale.ROOT)).append(".");
                }
                values.add(hyphen.toString());
            } else {
                values.add(clean.substring(0, 1).toUpperCase(Locale.ROOT) + ".");
            }
        }
        return String.join(" ", values);
    }

    private String cleanTitleForOutput(String title) {
        if (blank(title)) return null;
        String value = title.trim();
        if ("REFERENCE_METADATA_INCOMPLETE".equalsIgnoreCase(value)) return null;
        if ("Source details pending".equalsIgnoreCase(value)) return null;
        if (looksLikeFilenameTitle(value)) return null;
        return value;
    }

    private String canonicalDoiUrl(ReferenceEntry ref) {
        String doi = firstNonBlank(ref.getNormalizedDoi(), ref.getDoi());
        if (blank(doi)) return null;
        doi = doi.trim()
                .replaceFirst("(?i)^https?://(dx\\.)?doi\\.org/", "")
                .replaceFirst("(?i)^doi:\\s*", "")
                .trim();
        return doi.isBlank() ? null : "https://doi.org/" + doi;
    }

    private String normalizePages(String pages) {
        return pages == null ? null : pages.trim().replace("--", "-").replace("–", "-");
    }

    private boolean looksMalformedAuthor(ReferenceAuthor author) {
        String value = ((author.getGivenName() == null ? "" : author.getGivenName() + " ")
                + (author.getMiddleName() == null ? "" : author.getMiddleName() + " ")
                + (author.getFamilyName() == null ? "" : author.getFamilyName() + " ")
                + (author.getLiteralName() == null ? "" : author.getLiteralName())).toLowerCase(Locale.ROOT).trim();
        if (value.replaceAll("[^a-z]", "").matches("here|unknown|anonymous|pending")) return true;
        if (value.contains("type equation here") || value.contains("available online") || value.equals("research article")) return true;
        if (value.contains("& and") || value.matches(".*\\band\\s*$")) return true;
        if (value.contains("doi") || value.contains("issn") || value.contains("isbn")) return true;
        if (value.matches(".*\\b(algorithm|optimization|deployment|coverage|wireless|students)\\b.*")) return true;
        String[] words = value.split("\\s+");
        return words.length > 6 && (value.contains(" of ") || value.contains(" in ") || value.contains(" using ") || value.contains(" for "));
    }

    private String firstNonBlank(String first, String second) {
        return !blank(first) ? first : !blank(second) ? second : null;
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private boolean looksLikeFilenameTitle(String title) {
        if (title == null || title.isBlank()) return false;
        String value = title.trim();
        if ("REFERENCE_METADATA_INCOMPLETE".equalsIgnoreCase(value)) return true;
        if (value.matches("(?i).+\\.(pdf|docx?|txt)$")) return true;
        if (value.contains(" ")) return false;
        return value.matches("[A-Za-z0-9._-]{8,}") && (value.contains("-") || value.contains("_") || value.matches(".*\\d{3,}.*"));
    }
}
