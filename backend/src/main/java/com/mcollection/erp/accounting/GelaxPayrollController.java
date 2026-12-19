package com.mcollection.erp.accounting;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Confidential Employee Salary & Payroll Management.
 * Strictly Admin-only (PURCHASE_COST_VIEW): normal POS/Sales staff cannot view or mutate payroll.
 */
@RestController
@RequestMapping("/api/v1/finance/payroll")
@PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
public class GelaxPayrollController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final CompanyRepository companies;
    private final AuditService audit;

    public GelaxPayrollController(JdbcTemplate jdbc, CompanyRepository companies, AuditService audit) {
        this.jdbc = jdbc;
        this.companies = companies;
        this.audit = audit;
    }

    public record EmployeeUpsertRequest(
            String fullName,
            String mobile,
            String department,
            String designation,
            String assignedArea,
            String responsibilities,
            String joiningDate,
            BigDecimal monthlySalary,
            Integer salaryPaymentDay,
            String preferredPaymentMethod,
            String status,
            String notes
    ) {}

    public record AttendanceMarkRequest(
            UUID employeeId,
            String attendanceDate,
            String status,
            String workSummary
    ) {}

    public record PaySalaryRequest(
            UUID employeeId,
            int year,
            int month,
            BigDecimal advanceDeduction,
            BigDecimal otherDeduction,
            BigDecimal payAmount,
            String paymentDate,
            String paymentMethod,
            String referenceNo,
            String notes
    ) {}

    // --------------------------------------------------------- Employees

    @GetMapping("/employees")
    public List<Map<String, Object>> listEmployees() {
        return jdbc.queryForList("""
                SELECT id, employee_code, full_name, mobile, department, designation,
                       assigned_area, responsibilities,
                       joining_date, monthly_salary, salary_payment_day, preferred_payment_method,
                       status, notes, created_at
                FROM employees
                ORDER BY status ASC, full_name ASC
                """);
    }

    @PostMapping("/employees")
    @Transactional
    public Map<String, Object> createEmployee(@RequestBody EmployeeUpsertRequest req) {
        if (req.fullName() == null || req.fullName().isBlank()) {
            throw new ApiExceptions.ValidationException("Employee name is required.");
        }
        if (req.department() == null || req.department().isBlank()) {
            throw new ApiExceptions.ValidationException("Department is required.");
        }
        UUID companyId = companies.requirePrimary().getId();
        Long seq = jdbc.queryForObject("SELECT nextval('employee_code_seq')", Long.class);
        String code = "EMP-" + (seq != null ? seq : System.currentTimeMillis() % 10000L);
        UUID id = UUID.randomUUID();
        BigDecimal salary = req.monthlySalary() != null && req.monthlySalary().signum() >= 0
                ? req.monthlySalary() : BigDecimal.ZERO;
        int payDay = req.salaryPaymentDay() != null && req.salaryPaymentDay() >= 1 && req.salaryPaymentDay() <= 31
                ? req.salaryPaymentDay() : 5;
        String method = req.preferredPaymentMethod() != null && !req.preferredPaymentMethod().isBlank()
                ? req.preferredPaymentMethod().trim().toUpperCase(Locale.ROOT) : "UPI";
        LocalDate joinDate = req.joiningDate() != null && !req.joiningDate().isBlank()
                ? LocalDate.parse(req.joiningDate()) : null;

        jdbc.update("""
                INSERT INTO employees (id, company_id, employee_code, full_name, mobile, department, designation,
                    assigned_area, responsibilities, joining_date, monthly_salary, salary_payment_day,
                    preferred_payment_method, status, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?)
                """,
                id, companyId, code, req.fullName().trim(),
                req.mobile() != null ? req.mobile().trim() : null,
                req.department().trim(),
                req.designation() != null ? req.designation().trim() : null,
                req.assignedArea() != null ? req.assignedArea().trim() : null,
                req.responsibilities(),
                joinDate, salary, payDay, method, req.notes());

        audit.record("EMPLOYEE_CREATED", "EMPLOYEE", id,
                Map.of("code", code, "name", req.fullName().trim(), "monthlySalary", salary));
        return Map.of("id", id, "employeeCode", code, "fullName", req.fullName().trim());
    }

    @PutMapping("/employees/{id}")
    @Transactional
    public Map<String, Object> updateEmployee(@PathVariable UUID id, @RequestBody EmployeeUpsertRequest req) {
        List<Map<String, Object>> existing = jdbc.queryForList("SELECT id, monthly_salary FROM employees WHERE id = ?", id);
        if (existing.isEmpty()) {
            throw new ApiExceptions.NotFoundException("Employee not found");
        }
        BigDecimal salary = req.monthlySalary() != null && req.monthlySalary().signum() >= 0
                ? req.monthlySalary() : BigDecimal.ZERO;
        int payDay = req.salaryPaymentDay() != null && req.salaryPaymentDay() >= 1 && req.salaryPaymentDay() <= 31
                ? req.salaryPaymentDay() : 5;
        String method = req.preferredPaymentMethod() != null && !req.preferredPaymentMethod().isBlank()
                ? req.preferredPaymentMethod().trim().toUpperCase(Locale.ROOT) : "UPI";
        String status = "INACTIVE".equalsIgnoreCase(req.status()) ? "INACTIVE" : "ACTIVE";
        LocalDate joinDate = req.joiningDate() != null && !req.joiningDate().isBlank()
                ? LocalDate.parse(req.joiningDate()) : null;

        jdbc.update("""
                UPDATE employees
                SET full_name = ?, mobile = ?, department = ?, designation = ?,
                    assigned_area = ?, responsibilities = ?,
                    joining_date = ?, monthly_salary = ?, salary_payment_day = ?,
                    preferred_payment_method = ?, status = ?, notes = ?, updated_at = NOW()
                WHERE id = ?
                """,
                req.fullName().trim(),
                req.mobile() != null ? req.mobile().trim() : null,
                req.department().trim(),
                req.designation() != null ? req.designation().trim() : null,
                req.assignedArea() != null ? req.assignedArea().trim() : null,
                req.responsibilities(),
                joinDate, salary, payDay, method, status, req.notes(), id);

        // Update current-month PENDING salary row only (never mutate historical paid/previous months)
        LocalDate now = LocalDate.now(IST);
        jdbc.update("""
                UPDATE employee_salaries
                SET base_salary = ?,
                    net_payable = GREATEST(0, ? - advance_deduction - other_deduction),
                    remaining_amount = GREATEST(0, GREATEST(0, ? - advance_deduction - other_deduction) - paid_amount),
                    updated_at = NOW()
                WHERE employee_id = ? AND salary_year = ? AND salary_month = ? AND paid_amount = 0
                """, salary, salary, salary, id, now.getYear(), now.getMonthValue());

        audit.record("EMPLOYEE_UPDATED", "EMPLOYEE", id,
                Map.of("name", req.fullName().trim(), "monthlySalary", salary, "status", status));
        return Map.of("ok", true);
    }

    // --------------------------------------------------------- Monthly Payroll

    @GetMapping("/monthly")
    @Transactional
    public Map<String, Object> monthlyPayroll(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        LocalDate now = LocalDate.now(IST);
        int y = year != null ? year : now.getYear();
        int m = month != null ? month : now.getMonthValue();
        UUID companyId = companies.requirePrimary().getId();

        // Ensure every ACTIVE employee has a salary record for the requested month
        List<Map<String, Object>> activeEmps = jdbc.queryForList(
                "SELECT id, monthly_salary, salary_payment_day FROM employees WHERE status = 'ACTIVE'");
        for (Map<String, Object> emp : activeEmps) {
            UUID empId = (UUID) emp.get("id");
            BigDecimal base = bd(emp.get("monthly_salary"));
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM employee_salaries WHERE employee_id = ? AND salary_year = ? AND salary_month = ?",
                    Integer.class, empId, y, m);
            if (count == null || count == 0) {
                jdbc.update("""
                        INSERT INTO employee_salaries (id, company_id, employee_id, salary_year, salary_month,
                            base_salary, advance_deduction, other_deduction, net_payable, paid_amount, remaining_amount, status)
                        VALUES (?, ?, ?, ?, ?, ?, 0, 0, ?, 0, ?, 'PENDING')
                        ON CONFLICT (employee_id, salary_year, salary_month) DO NOTHING
                        """, UUID.randomUUID(), companyId, empId, y, m, base, base, base);
            }
        }

        LocalDate monthStart = LocalDate.of(y, m, 1);
        LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT es.id AS salary_id, es.employee_id, e.employee_code, e.full_name, e.mobile,
                       e.department, e.designation, e.assigned_area, e.responsibilities,
                       e.preferred_payment_method, e.salary_payment_day,
                       es.salary_year, es.salary_month, es.base_salary, es.advance_deduction,
                       es.other_deduction, es.net_payable, es.paid_amount, es.remaining_amount, es.status,
                       COALESCE(att.present_days, 0) AS present_days,
                       COALESCE(att.half_days, 0) AS half_days,
                       COALESCE(att.absent_days, 0) AS absent_days,
                       COALESCE(att.leave_days, 0) AS leave_days
                FROM employee_salaries es
                JOIN employees e ON e.id = es.employee_id
                LEFT JOIN (
                    SELECT employee_id,
                           COUNT(*) FILTER (WHERE status = 'PRESENT') AS present_days,
                           COUNT(*) FILTER (WHERE status = 'HALF_DAY') AS half_days,
                           COUNT(*) FILTER (WHERE status = 'ABSENT') AS absent_days,
                           COUNT(*) FILTER (WHERE status = 'LEAVE') AS leave_days
                    FROM employee_attendance
                    WHERE attendance_date >= ? AND attendance_date <= ?
                    GROUP BY employee_id
                ) att ON att.employee_id = e.id
                WHERE es.salary_year = ? AND es.salary_month = ?
                ORDER BY e.full_name ASC
                """, monthStart, monthEnd, y, m);

        BigDecimal totalExpense = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalPending = BigDecimal.ZERO;

        for (Map<String, Object> r : rows) {
            BigDecimal net = bd(r.get("net_payable"));
            BigDecimal paid = bd(r.get("paid_amount"));
            BigDecimal rem = bd(r.get("remaining_amount"));
            totalExpense = totalExpense.add(net);
            totalPaid = totalPaid.add(paid);
            totalPending = totalPending.add(rem);
        }

        String monthLabel = Month.of(m).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + y;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("year", y);
        out.put("month", m);
        out.put("monthLabel", monthLabel);
        out.put("activeEmployees", activeEmps.size());
        out.put("totalMonthlySalaryExpense", totalExpense);
        out.put("totalSalaryPaid", totalPaid);
        out.put("totalPendingSalary", totalPending);
        out.put("rows", rows);
        return out;
    }

    @PostMapping("/pay")
    @Transactional
    public Map<String, Object> paySalary(@RequestBody PaySalaryRequest req) {
        if (req.employeeId() == null) {
            throw new ApiExceptions.ValidationException("Employee is required.");
        }
        if (req.payAmount() == null || req.payAmount().signum() <= 0) {
            throw new ApiExceptions.ValidationException("Payment amount must be positive.");
        }
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;

        List<Map<String, Object>> empRows = jdbc.queryForList(
                "SELECT id, full_name, mobile, monthly_salary FROM employees WHERE id = ?", req.employeeId());
        if (empRows.isEmpty()) {
            throw new ApiExceptions.NotFoundException("Employee not found");
        }
        Map<String, Object> emp = empRows.get(0);

        // Ensure month record exists
        monthlyPayroll(req.year(), req.month());

        Map<String, Object> sal = jdbc.queryForMap("""
                SELECT id, base_salary, paid_amount
                FROM employee_salaries
                WHERE employee_id = ? AND salary_year = ? AND salary_month = ?
                FOR UPDATE
                """, req.employeeId(), req.year(), req.month());

        UUID salaryId = (UUID) sal.get("id");
        BigDecimal baseSalary = bd(sal.get("base_salary"));
        BigDecimal alreadyPaid = bd(sal.get("paid_amount"));
        BigDecimal adv = req.advanceDeduction() != null && req.advanceDeduction().signum() >= 0
                ? req.advanceDeduction() : BigDecimal.ZERO;
        BigDecimal oth = req.otherDeduction() != null && req.otherDeduction().signum() >= 0
                ? req.otherDeduction() : BigDecimal.ZERO;
        BigDecimal netPayable = baseSalary.subtract(adv).subtract(oth).max(BigDecimal.ZERO);
        BigDecimal remainingBefore = netPayable.subtract(alreadyPaid).max(BigDecimal.ZERO);

        if (req.payAmount().compareTo(remainingBefore) > 0) {
            throw new ApiExceptions.ValidationException(
                    "Pay amount " + req.payAmount() + " exceeds remaining salary " + remainingBefore);
        }

        BigDecimal newPaid = alreadyPaid.add(req.payAmount());
        BigDecimal newRemaining = netPayable.subtract(newPaid).max(BigDecimal.ZERO);
        String newStatus = newRemaining.signum() == 0 ? "PAID" : "PARTIALLY_PAID";

        jdbc.update("""
                UPDATE employee_salaries
                SET advance_deduction = ?, other_deduction = ?, net_payable = ?,
                    paid_amount = ?, remaining_amount = ?, status = ?, updated_at = NOW()
                WHERE id = ?
                """, adv, oth, netPayable, newPaid, newRemaining, newStatus, salaryId);

        LocalDate payDate = req.paymentDate() != null && !req.paymentDate().isBlank()
                ? LocalDate.parse(req.paymentDate()) : LocalDate.now(IST);
        String method = req.paymentMethod() != null && !req.paymentMethod().isBlank()
                ? req.paymentMethod().trim().toUpperCase(Locale.ROOT) : "UPI";

        // Record business expense in expense_records so Monthly P&L reflects actual salary outflow without double counting
        UUID expenseId = UUID.randomUUID();
        String expenseNo = "SAL-" + req.year() + String.format("%02d", req.month()) + "-" + (System.currentTimeMillis() % 100000L);
        String monthLabel = Month.of(req.month()).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + req.year();
        String empName = String.valueOf(emp.get("full_name"));

        jdbc.update("""
                INSERT INTO expense_records (id, company_id, expense_no, category, payee, amount,
                    payment_mode, expense_date, reference_no, description, status, approved_by, posted_by, created_by)
                VALUES (?, ?, ?, 'SALARY', ?, ?, ?, ?, ?, ?, 'PAID', ?, ?, ?)
                """,
                expenseId, companyId, expenseNo, empName, req.payAmount(),
                method, payDate, req.referenceNo(),
                "Salary payment for " + monthLabel + (req.notes() != null ? " — " + req.notes() : ""),
                userId, userId, userId);

        UUID payId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO salary_payments (id, company_id, employee_salary_id, employee_id,
                    amount, payment_date, payment_method, reference_no, expense_record_id, notes, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                payId, companyId, salaryId, req.employeeId(),
                req.payAmount(), payDate, method, req.referenceNo(), expenseId, req.notes(), userId);

        audit.record("SALARY_PAID", "EMPLOYEE_SALARY", salaryId,
                Map.of("employee", empName, "month", monthLabel, "amount", req.payAmount(), "method", method, "status", newStatus));

        return Map.of(
                "paymentId", payId,
                "expenseNo", expenseNo,
                "employeeName", empName,
                "employeeMobile", Objects.toString(emp.get("mobile"), ""),
                "monthLabel", monthLabel,
                "paidAmount", req.payAmount(),
                "remainingSalary", newRemaining,
                "status", newStatus,
                "paymentDate", payDate.toString(),
                "paymentMethod", method
        );
    }

    @GetMapping("/history")
    public List<Map<String, Object>> salaryHistory(
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String status) {
        return jdbc.queryForList("""
                SELECT sp.id AS payment_id, sp.employee_id, e.employee_code, e.full_name, e.mobile,
                       e.department, es.salary_year, es.salary_month, es.net_payable AS monthly_salary,
                       es.paid_amount AS total_paid, es.remaining_amount AS pending_amount,
                       es.status AS salary_status, sp.amount AS payment_amount,
                       sp.payment_date, sp.payment_method, sp.reference_no, sp.notes
                FROM salary_payments sp
                JOIN employees e ON e.id = sp.employee_id
                JOIN employee_salaries es ON es.id = sp.employee_salary_id
                WHERE (?::uuid IS NULL OR sp.employee_id = ?::uuid)
                  AND (?::int IS NULL OR es.salary_year = ?::int)
                  AND (?::int IS NULL OR es.salary_month = ?::int)
                  AND (?::text IS NULL OR es.status = ?::text)
                ORDER BY sp.payment_date DESC, sp.created_at DESC
                """, employeeId, employeeId, year, year, month, month,
                status != null && !status.isBlank() ? status : null,
                status != null && !status.isBlank() ? status : null);
    }

    @GetMapping("/attendance")
    public List<Map<String, Object>> getAttendance(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        LocalDate target = date != null && !date.isBlank() ? LocalDate.parse(date) : LocalDate.now(IST);
        return jdbc.queryForList("""
                SELECT e.id AS employee_id, e.employee_code, e.full_name, e.department,
                       e.assigned_area, e.responsibilities,
                       ?::date AS attendance_date,
                       COALESCE(ea.status, 'NOT_MARKED') AS status,
                       ea.work_summary
                FROM employees e
                LEFT JOIN employee_attendance ea
                  ON ea.employee_id = e.id AND ea.attendance_date = ?::date
                WHERE e.status = 'ACTIVE'
                ORDER BY e.full_name ASC
                """, target, target);
    }

    @PostMapping("/attendance")
    @Transactional
    public Map<String, Object> markAttendance(@RequestBody AttendanceMarkRequest req) {
        if (req.employeeId() == null) {
            throw new ApiExceptions.ValidationException("Employee is required.");
        }
        String st = req.status() != null ? req.status().trim().toUpperCase(Locale.ROOT) : "PRESENT";
        if (!List.of("PRESENT", "HALF_DAY", "ABSENT", "LEAVE").contains(st)) {
            throw new ApiExceptions.ValidationException("Invalid attendance status: " + st);
        }
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;
        LocalDate attDate = req.attendanceDate() != null && !req.attendanceDate().isBlank()
                ? LocalDate.parse(req.attendanceDate()) : LocalDate.now(IST);

        jdbc.update("""
                INSERT INTO employee_attendance (id, company_id, employee_id, attendance_date, status, work_summary, marked_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (employee_id, attendance_date)
                DO UPDATE SET status = EXCLUDED.status,
                              work_summary = EXCLUDED.work_summary,
                              marked_by = EXCLUDED.marked_by,
                              updated_at = NOW()
                """, UUID.randomUUID(), companyId, req.employeeId(), attDate, st, req.workSummary(), userId);

        audit.record("ATTENDANCE_MARKED", "EMPLOYEE_ATTENDANCE", req.employeeId(),
                Map.of("date", attDate.toString(), "status", st));
        return Map.of("ok", true, "date", attDate.toString(), "status", st);
    }

    private static BigDecimal bd(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal b) return b;
        return new BigDecimal(val.toString());
    }
}
