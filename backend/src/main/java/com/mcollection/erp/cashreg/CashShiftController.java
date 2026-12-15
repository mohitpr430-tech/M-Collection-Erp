package com.mcollection.erp.cashreg;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pos/shifts")
public class CashShiftController {

    private final CashShiftService shifts;

    public CashShiftController(CashShiftService shifts) {
        this.shifts = shifts;
    }

    @PostMapping("/open")
    @PreAuthorize("hasAuthority('" + Permissions.POS_OPEN_SHIFT + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public CashShiftService.ShiftView open(@RequestBody CashShiftService.OpenRequest req) {
        return shifts.open(req);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CLOSE_SHIFT + "')")
    public CashShiftService.ShiftView close(
            @PathVariable UUID id, @RequestBody CashShiftService.CloseRequest req,
            @org.springframework.web.bind.annotation.RequestHeader(
                    value = "Idempotency-Key", required = false) String idemKey) {
        return shifts.close(id, req, idemKey);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public CashShiftService.ShiftView get(@PathVariable UUID id) {
        return shifts.view(id);
    }

    @PostMapping("/{id}/cash-movements")
    @PreAuthorize("hasAuthority('" + Permissions.POS_OPEN_SHIFT + "')")
    public CashShiftService.ShiftView addMovement(@PathVariable UUID id,
                                                  @RequestBody CashShiftService.MovementRequest req) {
        return shifts.addMovement(id, req);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PageResponse<CashShiftService.ShiftView> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID terminalId,
            @RequestParam(required = false) UUID cashierId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<CashShift> p = shifts.search(status, terminalId, cashierId, page, size);
        return PageResponse.of(p, s -> shifts.view(s.getId()));
    }

    @GetMapping("/open")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<CashShiftService.ShiftView> openShifts() {
        return shifts.openShifts().stream().map(s -> shifts.view(s.getId())).toList();
    }
}
