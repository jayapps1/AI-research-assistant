package com.researchassistant.analysis.service;

import com.researchassistant.template.formatting.ReportFormattingProfile;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;

import java.math.BigInteger;

/**
 * Applies the canonical {@link ReportFormattingProfile} to a generated DOCX.
 *
 * <p>The report renderers write documents with the established Skilite style tokens (Times New Roman, body 12 pt,
 * Heading 1 = 14 pt, other headings = 13 pt, body line spacing 1.5). Rather than keep a second set of style rules
 * per renderer, those tokens are re-mapped here onto the single reviewed profile. For the neutral default profile
 * the mapping is the identity, so non-uploaded templates export exactly as before.
 */
final class DocxProfileStyler {

    private static final String TOKEN_FONT = "Times New Roman";
    private static final double TOKEN_BODY = 12.0;
    private static final double TOKEN_H1 = 14.0;
    private static final double TOKEN_H2 = 13.0;
    private static final double TOKEN_SPACING = 1.5;

    private DocxProfileStyler() {
    }

    static void applyPage(XWPFDocument doc, ReportFormattingProfile profile) {
        try {
            CTSectPr sectPr = doc.getDocument().getBody().isSetSectPr()
                    ? doc.getDocument().getBody().getSectPr()
                    : doc.getDocument().getBody().addNewSectPr();
            CTPageMar pageMar = sectPr.isSetPgMar() ? sectPr.getPgMar() : sectPr.addNewPgMar();
            pageMar.setTop(BigInteger.valueOf(profile.marginTwips(profile.marginTopMm())));
            pageMar.setRight(BigInteger.valueOf(profile.marginTwips(profile.marginRightMm())));
            pageMar.setBottom(BigInteger.valueOf(profile.marginTwips(profile.marginBottomMm())));
            pageMar.setLeft(BigInteger.valueOf(profile.marginTwips(profile.marginLeftMm())));
        } catch (Exception ignored) {
            // A missing margin override is preferable to failing the export.
        }
    }

    static void restyle(XWPFDocument doc, ReportFormattingProfile profile) {
        try {
            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                restyle(paragraph, profile);
            }
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        for (XWPFParagraph paragraph : cell.getParagraphs()) {
                            restyle(paragraph, profile);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Styling is best-effort; the document content is already complete.
        }
    }

    private static void restyle(XWPFParagraph paragraph, ReportFormattingProfile profile) {
        if (paragraph.getStyle() != null && paragraph.getStyle().matches("Heading[1-6]")) paragraph.setKeepNext(true);
        if (Math.abs(paragraph.getSpacingBetween() - TOKEN_SPACING) < 1e-6) {
            paragraph.setSpacingBetween(profile.lineSpacing());
        }
        for (XWPFRun run : paragraph.getRuns()) {
            String family = run.getFontFamily();
            if ((family == null || TOKEN_FONT.equalsIgnoreCase(family))
                    && !TOKEN_FONT.equalsIgnoreCase(profile.fontFamily())) {
                run.setFontFamily(profile.fontFamily());
            }
            Double size = run.getFontSizeAsDouble();
            if (size == null) {
                continue;
            }
            if (Math.abs(size - TOKEN_BODY) < 1e-6) {
                run.setFontSize(profile.bodyFontSizePt());
            } else if (Math.abs(size - TOKEN_H1) < 1e-6) {
                run.setFontSize(profile.heading1FontSizePt());
            } else if (Math.abs(size - TOKEN_H2) < 1e-6) {
                run.setFontSize(profile.heading2FontSizePt());
            }
        }
    }
}
