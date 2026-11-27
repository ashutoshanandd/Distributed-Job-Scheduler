package com.jobscheduler.service;

import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Element;
import com.lowagie.text.PageSize;
import com.lowagie.text.pdf.PdfWriter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class PdfService {

    @Value("${scheduler.pdf.storage-path:generated-pdfs}")
    private String storagePath;

    public String generatePdf(Long jobId, String title, String heading, String content)
            throws Exception {

        Path directory = Path.of(storagePath);
        Files.createDirectories(directory);

        String fileName = "job-" + jobId + ".pdf";
        Path filePath = directory.resolve(fileName);

        Document document = new Document(PageSize.A4);

        try {
            PdfWriter.getInstance(document, new FileOutputStream(filePath.toFile()));

            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 22);
            Font headingFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 12);

            Paragraph titleParagraph = new Paragraph(title, titleFont);
            titleParagraph.setAlignment(Element.ALIGN_CENTER);
            titleParagraph.setSpacingAfter(25);

            document.add(titleParagraph);

            document.add(new Paragraph(heading, headingFont));
            document.add(new Paragraph(" "));

            Paragraph bodyParagraph = new Paragraph(content, bodyFont);
            bodyParagraph.setLeading(18);
            document.add(bodyParagraph);

            document.add(new Paragraph(" "));
            document.add(new Paragraph(" "));

            Font footerFont = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 9);

            Paragraph timestamp = new Paragraph(
                    "Generated on: " +
                            LocalDateTime.now().format(
                                    DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")),
                    footerFont
            );

            timestamp.setAlignment(Element.ALIGN_RIGHT);
            document.add(timestamp);

        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }

        return filePath.toAbsolutePath().toString();
    }
}