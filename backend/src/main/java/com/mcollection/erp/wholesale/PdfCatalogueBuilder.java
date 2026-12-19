package com.mcollection.erp.wholesale;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java PDF 1.4 generator for GELAX ERP Wholesale Product Catalogue.
 * Embeds optimized JPEG thumbnails (DCTDecode) and excludes all financial/cost/rack data.
 */
public final class PdfCatalogueBuilder {

    private PdfCatalogueBuilder() {}

    public record CatalogueItem(
            String productCode,
            String productName,
            String modelName,
            String origin,
            String packaging,
            String totalPairs,
            String sizesSummary,
            byte[] imageBytes
    ) {}

    public static byte[] build(String generatedAtIst, String filterSummary, List<CatalogueItem> items) {
        try {
            List<byte[]> objects = new ArrayList<>();
            // 1: Catalog, 2: Pages, 3: FontRegular, 4: FontBold
            objects.add(null); // placeholder 1
            objects.add(null); // placeholder 2
            objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".getBytes(StandardCharsets.US_ASCII));
            objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>".getBytes(StandardCharsets.US_ASCII));

            int perPage = 5;
            List<Integer> pageObjIds = new ArrayList<>();
            int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) perPage));

            for (int p = 0; p < totalPages; p++) {
                int start = p * perPage;
                int end = Math.min(items.size(), start + perPage);
                List<CatalogueItem> slice = items.subList(start, end);

                StringBuilder cs = new StringBuilder();
                // Header banner
                cs.append("0.125 0.129 0.141 rg 36 742 523 64 re f\n");
                cs.append("1 1 1 rg BT /F2 18 Tf 50 780 Td (GELAX ERP - WHOLESALE PRODUCT CATALOGUE) Tj ET\n");
                cs.append("0.851 1 0 rg BT /F1 9 Tf 50 762 Td (Powered by Geeta Laxmi Enterprise | Generated: ")
                  .append(esc(generatedAtIst)).append(" IST | Page ").append(p + 1).append(" of ").append(totalPages).append(") Tj ET\n");
                cs.append("0.75 0.78 0.75 rg BT /F1 8 Tf 50 749 Td (Filter: ").append(esc(filterSummary)).append(") Tj ET\n");

                // Disclaimer bar
                cs.append("0.96 0.965 0.95 rg 36 716 523 20 re f\n");
                cs.append("0.25 0.25 0.25 rg BT /F1 8 Tf 44 723 Td (Notice: Live available stock excluding reserved units. Availability may change and must be reconfirmed before order acceptance.) Tj ET\n");

                List<String> xObjEntries = new ArrayList<>();
                if (slice.isEmpty()) {
                    cs.append("0.2 0.2 0.2 rg BT /F2 12 Tf 50 670 Td (No products match the selected catalogue filters.) Tj ET\n");
                }

                int yTop = 698;
                for (int i = 0; i < slice.size(); i++) {
                    CatalogueItem item = slice.get(i);
                    int cardY = yTop - (i * 130);
                    // Card border
                    cs.append("0.88 0.89 0.87 RG 0.8 w 36 ").append(cardY - 114).append(" 523 114 re S\n");

                    // Thumbnail image or placeholder
                    byte[] jpeg = toSmallJpeg(item.imageBytes());
                    if (jpeg != null) {
                        int imgObjId = objects.size() + 1;
                        String imgName = "Im" + imgObjId;
                        byte[] imgStream = buildImageXObject(jpeg, 96, 96);
                        objects.add(imgStream);
                        xObjEntries.add("/" + imgName + " " + imgObjId + " 0 R");
                        cs.append("q 86 0 0 86 48 ").append(cardY - 100).append(" cm /").append(imgName).append(" Do Q\n");
                    } else {
                        cs.append("0.95 0.96 0.94 rg 48 ").append(cardY - 100).append(" 86 86 re f\n");
                        cs.append("0.45 0.48 0.45 rg BT /F1 8 Tf 65 ").append(cardY - 60).append(" Td (NO IMAGE) Tj ET\n");
                    }

                    // Text block (strictly non-financial!)
                    cs.append("0.125 0.129 0.141 rg BT /F2 12 Tf 148 ").append(cardY - 24).append(" Td (")
                      .append(esc(item.productName())).append(") Tj ET\n");
                    cs.append("0.35 0.37 0.36 rg BT /F1 9.5 Tf 148 ").append(cardY - 40).append(" Td (Code: ")
                      .append(esc(item.productCode())).append("  |  Model: ").append(esc(item.modelName())).append(") Tj ET\n");
                    cs.append("0.35 0.37 0.36 rg BT /F1 9.5 Tf 148 ").append(cardY - 56).append(" Td (Origin: ")
                      .append(esc(item.origin())).append("  |  Packaging: ").append(esc(item.packaging())).append(") Tj ET\n");
                    cs.append("0.08 0.45 0.22 rg BT /F2 10 Tf 148 ").append(cardY - 74).append(" Td (Total Available Pairs: ")
                      .append(esc(item.totalPairs())).append(") Tj ET\n");

                    String sizesText = item.sizesSummary() != null ? item.sizesSummary() : "";
                    if (sizesText.length() > 78) sizesText = sizesText.substring(0, 75) + "...";
                    cs.append("0.2 0.22 0.21 rg BT /F1 9 Tf 148 ").append(cardY - 92).append(" Td (Sizes: ")
                      .append(esc(sizesText)).append(") Tj ET\n");
                }

                byte[] streamBytes = cs.toString().getBytes(StandardCharsets.ISO_8859_1);
                int contentObjId = objects.size() + 1;
                String contentHeader = "<< /Length " + streamBytes.length + " >>\nstream\n";
                String contentFooter = "\nendstream";
                objects.add(concat(contentHeader.getBytes(StandardCharsets.US_ASCII), streamBytes, contentFooter.getBytes(StandardCharsets.US_ASCII)));

                int pageObjId = objects.size() + 1;
                String xObjDict = xObjEntries.isEmpty() ? "" : " /XObject << " + String.join(" ", xObjEntries) + " >>";
                String pageDict = "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R >>"
                        + xObjDict + " >> /Contents " + contentObjId + " 0 R >>";
                objects.add(pageDict.getBytes(StandardCharsets.US_ASCII));
                pageObjIds.add(pageObjId);
            }

            StringBuilder kids = new StringBuilder();
            for (int pid : pageObjIds) kids.append(pid).append(" 0 R ");
            objects.set(0, "<< /Type /Catalog /Pages 2 0 R >>".getBytes(StandardCharsets.US_ASCII));
            objects.set(1, ("<< /Type /Pages /Kids [ " + kids + "] /Count " + pageObjIds.size() + " >>").getBytes(StandardCharsets.US_ASCII));

            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
            List<Integer> offsets = new ArrayList<>();
            for (int i = 0; i < objects.size(); i++) {
                offsets.add(pdf.size());
                pdf.write(((i + 1) + " 0 obj\n").getBytes(StandardCharsets.US_ASCII));
                pdf.write(objects.get(i));
                pdf.write("\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            }
            int xrefPos = pdf.size();
            pdf.write(("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n").getBytes(StandardCharsets.US_ASCII));
            for (int off : offsets) {
                pdf.write(String.format("%010d 00000 n \n", off).getBytes(StandardCharsets.US_ASCII));
            }
            pdf.write(("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xrefPos + "\n%%EOF").getBytes(StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build PDF catalogue", e);
        }
    }

    private static byte[] toSmallJpeg(byte[] raw) {
        if (raw == null || raw.length == 0) return null;
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(raw));
            if (src == null) return null;
            BufferedImage scaled = new BufferedImage(96, 96, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = scaled.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 96, 96);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, 96, 96, null);
            g.dispose();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(scaled, "jpg", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] buildImageXObject(byte[] jpeg, int w, int h) throws Exception {
        String header = "<< /Type /XObject /Subtype /Image /Width " + w + " /Height " + h
                + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpeg.length + " >>\nstream\n";
        return concat(header.getBytes(StandardCharsets.US_ASCII), jpeg, "\nendstream".getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] concat(byte[] a, byte[] b, byte[] c) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(a.length + b.length + c.length);
        out.write(a);
        out.write(b);
        out.write(c);
        return out.toByteArray();
    }

    private static String esc(String s) {
        return Objects.toString(s, "")
                .replaceAll("[^\\x20-\\x7E]", " ")
                .replace("\\", "\\\\")
                .replace("(", "\\(")
                .replace(")", "\\)");
    }
}
