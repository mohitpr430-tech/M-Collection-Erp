package com.mcollection.erp.integrations;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Integration error center: categorize, retry, resolve with operator notes. */
@Service
public class IntegrationErrorService {

    private final IntegrationErrorLogRepository repo;
    private final CompanyRepository companies;
    private final ChannelService channels;

    public IntegrationErrorService(IntegrationErrorLogRepository repo, CompanyRepository companies,
                                   ChannelService channels) {
        this.repo = repo;
        this.companies = companies;
        this.channels = channels;
    }

    @Transactional
    public void log(SalesChannel channel, String category, String message,
                    String referenceType, String referenceId) {
        IntegrationErrorLog e = new IntegrationErrorLog();
        e.setCompanyId(companies.requirePrimary().getId());
        e.setChannelId(channel == null ? null : channel.getId());
        if (!List.of("AUTHENTICATION_ERROR", "PERMISSION_ERROR", "API_RATE_LIMIT", "NETWORK_ERROR",
                "INVALID_PAYLOAD", "SKU_MAPPING_ERROR", "PRODUCT_VALIDATION_ERROR",
                "INVENTORY_SYNC_ERROR", "DUPLICATE_EVENT", "ORDER_IMPORT_ERROR",
                "PAYMENT_SYNC_ERROR", "EXTERNAL_PLATFORM_ERROR").contains(category)) {
            category = "EXTERNAL_PLATFORM_ERROR";
        }
        e.setCategory(category);
        e.setSeverity("ERROR");
        e.setMessage(message == null ? "unspecified error" :
                message.length() > 580 ? message.substring(0, 580) : message);
        e.setReferenceType(referenceType);
        e.setReferenceId(referenceId);
        e.setRetryCount(0);
        e.setResolutionStatus("OPEN");
        repo.save(e);
    }

    public Page<IntegrationErrorLog> search(String resolution, String category, UUID channelId,
                                            int page, int size) {
        return repo.search(companies.requirePrimary().getId(),
                resolution == null || resolution.isBlank() ? null : resolution,
                category == null || category.isBlank() ? null : category,
                channelId, PageRequest.of(page, Math.min(size, 100)));
    }

    public IntegrationsDtos.ErrorView view(UUID id) {
        IntegrationErrorLog e = repo.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Error not found"));
        return view(e);
    }

    private IntegrationsDtos.ErrorView view(IntegrationErrorLog e) {
        return new IntegrationsDtos.ErrorView(e.getId(), e.getChannelId(),
                e.getChannelId() == null ? null : channelCode(e.getChannelId()),
                e.getCategory(), e.getSeverity(), e.getMessage(), e.getReferenceType(),
                e.getReferenceId(), e.getRetryCount(),
                e.getNextRetryAt() == null ? null : e.getNextRetryAt().toString(),
                e.getResolutionStatus(), e.getOperatorNotes(),
                e.getResolvedAt() == null ? null : e.getResolvedAt().toString(),
                e.getCreatedAt().toString());
    }

    private String channelCode(UUID channelId) {
        try {
            return channels.view(channelId).code();
        } catch (Exception e) {
            return "?";
        }
    }

    /** Operator resolution: RESOLVED (with notes) or back to RETRYING. */
    @Transactional
    public IntegrationsDtos.ErrorView resolve(UUID id, IntegrationsDtos.ErrorResolveRequest req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_ERROR_RESOLVE);
        IntegrationErrorLog e = repo.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Error not found"));
        if (!List.of("OPEN", "RETRYING", "RESOLVED", "DEAD_LETTER").contains(req.resolutionStatus())) {
            throw new ApiExceptions.ValidationException("Invalid resolution status");
        }
        if ("RESOLVED".equals(req.resolutionStatus()) && (req.operatorNotes() == null
                || req.operatorNotes().isBlank())) {
            throw new ApiExceptions.ValidationException("Resolving an error requires operator notes");
        }
        e.setResolutionStatus(req.resolutionStatus());
        e.setOperatorNotes(req.operatorNotes());
        if ("RESOLVED".equals(req.resolutionStatus())) {
            e.setResolvedBy(SecurityUtils.requireUser().userId());
            e.setResolvedAt(OffsetDateTime.now());
        }
        repo.save(e);
        return view(e.getId());
    }
}
