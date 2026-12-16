package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sync jobs — THE single scheduler in the ERP (no pre-existing scheduler
 * existed; INTEGRATION-ARCHITECTURE.md §5 documents why Spring @Scheduled was
 * chosen over a second broker-based system). Job claiming uses
 * FOR UPDATE SKIP LOCKED so overlapping ticks never double-run. Failures
 * retry with exponential backoff (2^n minutes) and dead-letter after
 * max_attempts; manual retry resets the schedule. Jobs never fabricate
 * success: INVENTORY_SYNC runs the real allocation engine (which records
 * SKIPPED_UNSUPPORTED for connectors without push APIs).
 */
@Service
public class SyncJobService {

    private final ChannelSyncJobRepository jobs;
    private final ChannelService channels;
    private final InventoryAllocationService inventory;
    private final IntegrationErrorService errors;
    private final CompanyRepository companies;
    private final AuditService audit;

    public SyncJobService(ChannelSyncJobRepository jobs, ChannelService channels,
                          InventoryAllocationService inventory, IntegrationErrorService errors,
                          CompanyRepository companies, AuditService audit) {
        this.jobs = jobs;
        this.channels = channels;
        this.inventory = inventory;
        this.errors = errors;
        this.companies = companies;
        this.audit = audit;
    }

    // ------------------------------------------------------------------- CRUD

    @Transactional
    public UUID create(UUID channelId, IntegrationsDtos.JobUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_JOB_MANAGE);
        if (!List.of("PRODUCT_SYNC", "INVENTORY_SYNC", "PRICE_SYNC", "ORDER_IMPORT", "PAYMENT_SYNC",
                "RETURN_SYNC", "STATUS_SYNC", "RECONCILE").contains(req.jobType())) {
            throw new ApiExceptions.ValidationException("Invalid job type");
        }
        ChannelSyncJob j = new ChannelSyncJob();
        j.setCompanyId(companies.requirePrimary().getId());
        j.setChannelId(channelId);
        j.setJobType(req.jobType());
        j.setStatus("PENDING");
        j.setAttempts(0);
        j.setMaxAttempts(req.maxAttempts() == null || req.maxAttempts() < 1 ? 5 : req.maxAttempts());
        j.setNextRunAt(OffsetDateTime.now());
        j.setPayload(req.payload() == null ? "{}" : json(req.payload()));
        j.setRunBy(SecurityUtils.requireUser().userId());
        j = jobs.save(j);
        audit.record("SYNC_JOB_CREATED", "CHANNEL_SYNC_JOB", j.getId(),
                Map.of("jobType", j.getJobType(), "channelId", String.valueOf(channelId)));
        return j.getId();
    }

    @Transactional
    public void retry(UUID id) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_JOB_MANAGE);
        ChannelSyncJob j = jobs.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Job not found"));
        if (j.getStatus().equals("RUNNING")) {
            throw new ApiExceptions.ConflictException("Job is currently running");
        }
        j.setStatus("PENDING");
        j.setAttempts(0);
        j.setNextRunAt(OffsetDateTime.now());
        j.setLastError(null);
        jobs.save(j);
        audit.record("SYNC_JOB_RETRIED", "CHANNEL_SYNC_JOB", id, Map.of());
    }

    /** Execute due jobs — the ERP's only scheduler tick (60 s). */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void runDueJobs() {
        for (int i = 0; i < 5; i++) { // bounded work per tick
            UUID jobId;
            try {
                jobId = claimNext().orElse(null);
            } catch (Exception e) {
                return; // DB briefly unavailable — next tick retries
            }
            if (jobId == null) return;
            execute(jobId);
        }
    }

    @Transactional
    public java.util.Optional<UUID> claimNext() {
        return jobs.claimDueJob().map(ChannelSyncJob::getId);
    }

    @Transactional
    public void execute(UUID jobId) {
        ChannelSyncJob j = jobs.findById(jobId).orElse(null);
        if (j == null) return;
        if (j.getChannelId() != null) {
            SalesChannel channel = channels.require(j.getChannelId());
            if ("DISABLED".equals(channel.getConnectionStatus())
                    || "SYNC_PAUSED".equals(channel.getConnectionStatus())) {
                j.setNextRunAt(OffsetDateTime.now().plusMinutes(15)); // park, do not fail
                jobs.save(j);
                return;
            }
        }
        j.setStatus("RUNNING");
        j.setLastRunAt(OffsetDateTime.now());
        jobs.save(j);
        try {
            Map<String, Object> result = switch (j.getJobType()) {
                case "INVENTORY_SYNC" -> {
                    if (j.getChannelId() == null) {
                        throw new ApiExceptions.ValidationException("INVENTORY_SYNC needs a channel");
                    }
                    yield inventory.syncChannel(j.getChannelId());
                }
                case "RECONCILE" -> {
                    if (j.getChannelId() == null) {
                        throw new ApiExceptions.ValidationException("RECONCILE needs a channel");
                    }
                    yield inventory.reconcile(j.getChannelId());
                }
                // connectors without pull APIs cannot fetch — recorded, retried, honest
                case "PRODUCT_SYNC", "ORDER_IMPORT", "PAYMENT_SYNC", "RETURN_SYNC", "STATUS_SYNC",
                     "PRICE_SYNC" -> {
                    String type = j.getChannelId() == null ? j.getJobType()
                            : channels.require(j.getChannelId()).getChannelType() + "/" + j.getJobType();
                    throw new ApiExceptions.ValidationException(
                            "No pull-API connector is active for " + type
                            + " — schedule this job once the platform connector ships (NEEDS CREDENTIALS)");
                }
                default -> throw new ApiExceptions.ValidationException("Unknown job type");
            };
            j.setStatus("SUCCESS");
            j.setLastError(null);
            jobs.save(j);
        } catch (Exception e) {
            j.setAttempts(j.getAttempts() + 1);
            j.setLastError(e.getMessage() == null ? "failed" : e.getMessage().substring(0,
                    Math.min(480, e.getMessage().length())));
            if (j.getAttempts() >= j.getMaxAttempts()) {
                j.setStatus("DEAD_LETTER");
                errors.log(j.getChannelId() == null ? null : channels.require(j.getChannelId()),
                        "EXTERNAL_PLATFORM_ERROR",
                        "Job " + j.getJobType() + " dead-lettered after " + j.getAttempts()
                                + " attempts: " + j.getLastError(),
                        "CHANNEL_SYNC_JOB", j.getId().toString());
            } else {
                // exponential backoff: 2^attempts minutes
                long backoffMinutes = 1L << Math.min(j.getAttempts(), 6);
                j.setStatus("PENDING");
                j.setNextRunAt(OffsetDateTime.now().plusMinutes(backoffMinutes));
            }
            jobs.save(j);
        }
    }

    public Page<ChannelSyncJob> search(String status, String jobType, UUID channelId, int page, int size) {
        return jobs.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status,
                jobType == null || jobType.isBlank() ? null : jobType,
                channelId, PageRequest.of(page, Math.min(size, 100)));
    }

    public IntegrationsDtos.JobView view(UUID id) {
        ChannelSyncJob j = jobs.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Job not found"));
        return new IntegrationsDtos.JobView(j.getId(), j.getChannelId(),
                j.getChannelId() == null ? null : channels.view(j.getChannelId()).code(),
                j.getJobType(), j.getStatus(), j.getAttempts(), j.getMaxAttempts(),
                j.getNextRunAt().toString(),
                j.getLastRunAt() == null ? null : j.getLastRunAt().toString(),
                j.getLastError(), j.getPayload());
    }

    private String json(Map<String, Object> map) {
        try {
            return new tools.jackson.databind.ObjectMapper().writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }
}
