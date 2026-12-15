package com.mcollection.erp.inventory;

import com.mcollection.erp.company.Company;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

/**
 * Document numbering: MC-<TYPE>-<seq> from doc_sequences (SELECT/FOR UPDATE
 * discipline via atomic INSERT ... ON CONFLICT DO UPDATE ... RETURNING).
 * Prefixes and padding come from companies.doc_numbering (V7 seeds MV/OS/ADJ/CNT).
 */
@Service
public class DocNumberService {

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public DocNumberService(CompanyRepository companies, JdbcTemplate jdbc) {
        this.companies = companies;
        this.jdbc = jdbc;
    }

    /** @param docType e.g. MV, OS, ADJ, CNT (must exist in doc_numbering config) */
    @Transactional(propagation = Propagation.MANDATORY)
    public String next(String docType) {
        Company company = companies.requirePrimary();
        JsonNode cfg;
        try {
            cfg = new tools.jackson.databind.ObjectMapper()
                    .readTree(company.getDocNumbering() == null || company.getDocNumbering().isBlank()
                            ? "{}" : company.getDocNumbering());
        } catch (Exception e) {
            throw new IllegalStateException("Invalid doc_numbering JSON", e);
        }
        JsonNode typeCfg = cfg.path(docType);
        String prefix = typeCfg.path("prefix").asText("MC-" + docType);
        int padding = Math.min(Math.max(typeCfg.path("padding").asInt(6), 1), 12);

        Long seq = jdbc.queryForObject(
                "INSERT INTO doc_sequences (pattern_key, last_value) VALUES (?, 1) " +
                "ON CONFLICT (pattern_key) DO UPDATE SET last_value = doc_sequences.last_value + 1, updated_at = now() " +
                "RETURNING last_value", Long.class, company.getId() + "." + docType);
        if (seq == null) throw new IllegalStateException("Document sequence did not return a value");
        return prefix + "-" + String.format("%0" + padding + "d", seq);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Map<String, String> nextMany(String docType, int count) {
        var out = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < count; i++) out.put(String.valueOf(i), next(docType));
        return out;
    }
}
