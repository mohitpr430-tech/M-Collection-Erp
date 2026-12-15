package com.mcollection.erp.product.importexport;

import com.mcollection.erp.catalog.brand.Brand;
import com.mcollection.erp.catalog.brand.BrandRepository;
import com.mcollection.erp.catalog.category.Category;
import com.mcollection.erp.catalog.category.CategoryRepository;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Product CSV import/export.
 *
 * Row semantics: one row = one variant. Rows sharing a product code group
 * into one product. Validation happens BEFORE any commit (preview), and the
 * commit is all-or-nothing per job, so invalid rows never corrupt existing
 * product data.
 */
@Service
public class CsvProductService {

    public static final String[] HEADERS = {
            "type", "name", "code", "article_no", "category_code", "brand_name", "origin",
            "description", "size_system", "size_value", "color_name", "packaging", "selling_price"
    };

    private final ImportJobRepository jobs;
    private final ImportJobRowRepository rows;
    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final com.mcollection.erp.product.settings.SystemSettingsService settings;
    private final com.mcollection.erp.company.CompanyRepository companies;
    private final com.mcollection.erp.audit.AuditService audit;

    public CsvProductService(ImportJobRepository jobs, ImportJobRowRepository rows, ProductRepository products,
                             ProductVariantRepository variants, CategoryRepository categories,
                             BrandRepository brands,
                             com.mcollection.erp.product.settings.SystemSettingsService settings,
                             com.mcollection.erp.company.CompanyRepository companies,
                             com.mcollection.erp.audit.AuditService audit) {
        this.jobs = jobs;
        this.rows = rows;
        this.products = products;
        this.variants = variants;
        this.categories = categories;
        this.brands = brands;
        this.settings = settings;
        this.companies = companies;
        this.audit = audit;
    }

    private int maxRows() {
        return (int) settings.get(com.mcollection.erp.product.settings.SystemSettingsService.IMPORT_LIMITS)
                .path("maxRows").asLong(5000);
    }

    public byte[] template() {
        try (StringWriter sw = new StringWriter();
             CSVPrinter printer = CSVFormat.DEFAULT.builder().setHeader(HEADERS).get().print(sw)) {
            printer.flush();
            return sw.toString().getBytes(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot build CSV template", e);
        }
    }

    @Transactional
    public ImportJob uploadAndValidate(UUID companyId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiExceptions.ValidationException("CSV file is empty");
        }
        ImportJob job = new ImportJob();
        job.setCompanyId(companyId);
        job.setJobType("IMPORT");
        job.setStatus("VALIDATING");
        job.setFileName(file.getOriginalFilename());
        job.setCreatedBy(SecurityUtils.currentUser() != null ? SecurityUtils.currentUser().userId() : null);
        jobs.save(job);

        List<String> problems = new ArrayList<>();
        int total = 0;
        int valid = 0;
        int errors = 0;
        Set<String> seenProductCodes = new HashSet<>();
        Set<String> seenDimensions = new HashSet<>();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8));
             CSVParser parser = CSVFormat.DEFAULT.builder()
                     .setHeader()
                     .setSkipHeaderRecord(true)
                     .setIgnoreHeaderCase(true)
                     .setTrim(true)
                     .get()
                     .parse(reader)) {
            validateHeaders(parser.getHeaderNames());
            for (CSVRecord rec : parser) {
                total++;
                if (total > maxRows()) {
                    throw new ApiExceptions.ValidationException("File exceeds the maximum of " + maxRows() + " rows");
                }
                List<String> rowErrors = validateRow(rec, seenProductCodes, seenDimensions);
                ImportJobRow row = new ImportJobRow();
                row.setJobId(job.getId());
                row.setRowNumber((int) rec.getRecordNumber());
                row.setRawData(toJson(rec));
                if (rowErrors.isEmpty()) {
                    row.setStatus("VALID");
                    valid++;
                    String code = rec.get("code").trim().toUpperCase();
                    if (!code.isEmpty()) seenProductCodes.add(code);
                    seenDimensions.add(dimensionKey(rec));
                } else {
                    row.setStatus("ERROR");
                    row.setErrorMessages(String.join(" | ", rowErrors));
                    errors++;
                    if (problems.size() < 20) problems.add("Row " + rec.getRecordNumber() + ": " + String.join("; ", rowErrors));
                }
                rows.save(row);
            }
        } catch (IOException e) {
            throw new ApiExceptions.BadRequestException("Cannot read CSV file");
        } catch (IllegalArgumentException e) {
            throw new ApiExceptions.ValidationException("Malformed CSV: " + e.getMessage());
        }

        job.setTotalRows(total);
        job.setValidRows(valid);
        job.setErrorRows(errors);
        job.setStatus(errors > 0 ? "AWAITING_REVIEW" : (valid == 0 ? "FAILED" : "AWAITING_REVIEW"));
        if (valid == 0 && errors > 0) {
            job.setStatus("FAILED");
        }
        job.setErrorSummary(problems.isEmpty() ? null : String.join("\n", problems));
        ImportJob saved = jobs.save(job);
        audit.record("PRODUCT_IMPORT_UPLOADED", "IMPORT_JOB", saved.getId(),
                java.util.Map.of("fileName", String.valueOf(saved.getFileName()),
                        "valid", saved.getValidRows(), "errors", saved.getErrorRows()));
        return saved;
    }

    /** All-or-nothing commit of VALID rows. */
    @Transactional
    public ImportJob commit(UUID jobId) {
        ImportJob job = jobs.findById(jobId).orElseThrow(() -> new ApiExceptions.NotFoundException("Import job not found"));
        if (!"AWAITING_REVIEW".equals(job.getStatus())) {
            throw new ApiExceptions.ConflictException("Job is not awaiting review (status: " + job.getStatus() + ")");
        }
        int createdProducts = 0;
        int createdVariants = 0;
        Set<String> createdProductsCodes = new HashSet<>();
        try {
            for (ImportJobRow row : rows.findByJobIdOrderByRowNumberAsc(jobId)) {
                if (!"VALID".equals(row.getStatus())) continue;
                Map<String, String> rec = fromJson(row.getRawData());
                String productCode = rec.getOrDefault("code", "").trim().toUpperCase();
                Product product = products.findByCompanyIdAndLowerCode(job.getCompanyId(), productCode)
                        .orElseGet(() -> {
                            Product p = new Product();
                            p.setCompanyId(job.getCompanyId());
                            p.setCode(productCode);
                            return p;
                        });
                boolean isNew = product.getName() == null;
                if (!createdProductsCodes.contains(productCode)) {
                    product.setType(mapType(rec.get("type")));
                    product.setName(rec.get("name").trim());
                    product.setArticleNo(nullIfBlank(rec.get("article_no")));
                    product.setDescription(nullIfBlank(rec.get("description")));
                    product.setOrigin(nullIfBlankUpper(rec.get("origin")));
                    String categoryCode = rec.getOrDefault("category_code", "").trim().toUpperCase();
                    if (!categoryCode.isEmpty()) {
                        Category category = categories.findByCompanyIdAndCodeIgnoreCase(job.getCompanyId(), categoryCode)
                                .orElseThrow(() -> new ApiExceptions.ValidationException(
                                        "Unknown category_code " + categoryCode));
                        product.setCategoryId(category.getId());
                    }
                    String brandName = rec.getOrDefault("brand_name", "").trim();
                    if (!brandName.isEmpty()) {
                        Brand brand = brands.findByCompanyIdAndLowerName(job.getCompanyId(), brandName.toLowerCase())
                                .orElseThrow(() -> new ApiExceptions.ValidationException(
                                        "Unknown brand_name " + brandName));
                        product.setBrandId(brand.getId());
                    }
                    products.save(product);
                    if (isNew) createdProducts++;
                    createdProductsCodes.add(productCode);
                }
                ProductVariant v = new ProductVariant();
                v.setProductId(product.getId());
                v.setSizeSystem(nullIfBlankUpper(rec.get("size_system")));
                v.setSizeValue(nullIfBlankUpper(rec.get("size_value")));
                v.setColorName(nullIfBlankUpper(rec.get("color_name")));
                v.setPackaging(nullIfBlankUpper(rec.get("packaging")));
                String price = rec.getOrDefault("selling_price", "").trim();
                if (!price.isEmpty()) {
                    try {
                        v.setSellingPrice(new BigDecimal(price));
                    } catch (NumberFormatException nfe) {
                        throw new ApiExceptions.ValidationException("Invalid selling_price on row " + row.getRowNumber());
                    }
                }
                v.setStatus("ACTIVE");
                variants.save(v);
                createdVariants++;
            }
        } catch (RuntimeException e) {
            job.setStatus("FAILED");
            job.setErrorSummary("Commit aborted: " + e.getMessage() + " — no rows were committed.");
            jobs.save(job);
            throw e;
        }
        job.setStatus("COMMITTED");
        job.setCommittedAt(OffsetDateTime.now());
        job.setErrorSummary(createdProducts + " products, " + createdVariants + " variants created");
        ImportJob saved = jobs.save(job);
        audit.record("PRODUCT_IMPORT_COMMITTED", "IMPORT_JOB", saved.getId(),
                java.util.Map.of("valid", saved.getValidRows(),
                        "summary", saved.getErrorSummary() != null ? saved.getErrorSummary() : ""));
        return saved;
    }

    // ------------------------------------------------------------ validation

    private void validateHeaders(List<String> headerNames) {
        if (headerNames == null) throw new ApiExceptions.ValidationException("CSV has no header row");
        Set<String> headers = new HashSet<>();
        headerNames.forEach(h -> headers.add(h.trim().toLowerCase()));
        for (String required : List.of("type", "name", "code")) {
            if (!headers.contains(required)) {
                throw new ApiExceptions.ValidationException("Missing required column: " + required);
            }
        }
    }

    private List<String> validateRow(CSVRecord rec, Set<String> seenProductCodes, Set<String> seenDimensions) {
        List<String> errs = new ArrayList<>();
        String type = rec.isMapped("type") ? rec.get("type").trim().toUpperCase() : "";
        String name = rec.isMapped("name") ? rec.get("name").trim() : "";
        String code = rec.isMapped("code") ? rec.get("code").trim() : "";
        if (!List.of("SHOES", "CLOTHING", "GENERAL").contains(type)) errs.add("type must be SHOES, CLOTHING or GENERAL");
        if (name.isEmpty()) errs.add("name is required");
        if (code.isEmpty()) errs.add("code is required");
        else if (products.existsByCompanyIdAndLowerCode(nullSafeCompanyId(), code.toLowerCase())) {
            errs.add("product code already exists: " + code);
        }
        String origin = rec.isMapped("origin") ? rec.get("origin").trim().toUpperCase() : "";
        if (!origin.isEmpty() && !List.of("CHINA", "INDIA").contains(origin)) errs.add("origin must be CHINA or INDIA");
        String packaging = rec.isMapped("packaging") ? rec.get("packaging").trim().toUpperCase().replace(' ', '_') : "";
        if (!packaging.isEmpty() && !List.of("BOX", "WITHOUT_BOX").contains(packaging)) {
            errs.add("packaging must be BOX or WITHOUT_BOX");
        }
        String price = rec.isMapped("selling_price") ? rec.get("selling_price").trim() : "";
        if (!price.isEmpty()) {
            try {
                BigDecimal p = new BigDecimal(price);
                if (p.signum() < 0) errs.add("selling_price cannot be negative");
            } catch (NumberFormatException e) {
                errs.add("selling_price is not a valid number");
            }
        }
        String categoryCode = rec.isMapped("category_code") ? rec.get("category_code").trim().toUpperCase() : "";
        if (!categoryCode.isEmpty()
                && categories.findByCompanyIdAndCodeIgnoreCase(nullSafeCompanyId(), categoryCode).isEmpty()) {
            errs.add("unknown category_code: " + categoryCode);
        }
        String brandName = rec.isMapped("brand_name") ? rec.get("brand_name").trim() : "";
        if (!brandName.isEmpty()
                && brands.findByCompanyIdAndLowerName(nullSafeCompanyId(), brandName.toLowerCase()).isEmpty()) {
            errs.add("unknown brand_name: " + brandName);
        }
        // duplicate detection within the file
        if (!code.isEmpty()) {
            String dimKey = dimensionKey(rec);
            if (seenProductCodes.contains(code.toUpperCase()) && seenDimensions.contains(dimKey)) {
                errs.add("duplicate product+dimension row within the file");
            }
        }
        return errs;
    }

    private UUID nullSafeCompanyId() {
        var principal = SecurityUtils.currentUser();
        if (principal != null && principal.companyId() != null) return principal.companyId();
        return companies.requirePrimary().getId();
    }

    private static String dimensionKey(CSVRecord rec) {
        String code = rec.isMapped("code") ? rec.get("code").trim().toUpperCase() : "";
        String size = rec.isMapped("size_value") ? rec.get("size_value").trim().toUpperCase() : "";
        String color = rec.isMapped("color_name") ? rec.get("color_name").trim().toUpperCase() : "";
        String packaging = rec.isMapped("packaging") ? rec.get("packaging").trim().toUpperCase().replace(' ', '_') : "";
        return code + "|" + size + "|" + color + "|" + packaging;
    }

    private static String mapType(String type) {
        String t = type == null ? "" : type.trim().toUpperCase();
        return switch (t) {
            case "SHOES", "CLOTHING", "GENERAL" -> t;
            default -> "GENERAL";
        };
    }

    private static String nullIfBlank(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    private static String nullIfBlankUpper(String s) {
        String v = nullIfBlank(s);
        return v == null ? null : v.toUpperCase();
    }

    private static String toJson(CSVRecord rec) {
        Map<String, String> map = new LinkedHashMap<>();
        rec.getParser().getHeaderNames().forEach(h -> map.put(h, rec.isMapped(h) ? rec.get(h) : ""));
        try {
            return new tools.jackson.databind.ObjectMapper().writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }

    private static Map<String, String> fromJson(String json) {
        try {
            return new tools.jackson.databind.ObjectMapper().readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    // ------------------------------------------------------------ export

    @org.springframework.transaction.annotation.Transactional
    public byte[] exportProducts(UUID companyId, String q, String status) {
        try (StringWriter sw = new StringWriter();
             CSVPrinter printer = CSVFormat.DEFAULT.builder().setHeader(HEADERS).get().print(sw)) {
            List<Product> list = products.findByCompanyId(companyId);
            for (Product p : list) {
                if (status != null && !status.isBlank() && !status.equals(p.getStatus())) continue;
                if (q != null && !q.isBlank()
                        && !p.getName().toLowerCase().contains(q.toLowerCase())
                        && !p.getCode().toLowerCase().contains(q.toLowerCase())) continue;
                Category c = p.getCategoryId() != null ? categories.findById(p.getCategoryId()).orElse(null) : null;
                Brand b = p.getBrandId() != null ? brands.findById(p.getBrandId()).orElse(null) : null;
                List<ProductVariant> vs = variants.findByProductIdOrderBySizeValueAscColorNameAsc(p.getId());
                if (vs.isEmpty()) {
                    printer.printRecord(p.getType(), p.getName(), p.getCode(), nullToEmpty(p.getArticleNo()),
                            c != null ? c.getCode() : "", b != null ? b.getName() : "",
                            nullToEmpty(p.getOrigin()), nullToEmpty(p.getDescription()),
                            "", "", "", "", "");
                } else {
                    for (ProductVariant v : vs) {
                        printer.printRecord(p.getType(), p.getName(), p.getCode(), nullToEmpty(p.getArticleNo()),
                                c != null ? c.getCode() : "", b != null ? b.getName() : "",
                                nullToEmpty(v.getOrigin() != null ? v.getOrigin() : p.getOrigin()),
                                nullToEmpty(p.getDescription()),
                                nullToEmpty(v.getSizeSystem()), nullToEmpty(v.getSizeValue()),
                                nullToEmpty(v.getColorName()), nullToEmpty(v.getPackaging()),
                                v.getSellingPrice() != null ? v.getSellingPrice().toPlainString() : "");
                    }
                }
            }
            printer.flush();
            audit.record("PRODUCT_EXPORTED", "PRODUCT", null,
                    java.util.Map.of("q", q != null ? q : "", "status", status != null ? status : ""));
            return sw.toString().getBytes(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Export failed", e);
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
