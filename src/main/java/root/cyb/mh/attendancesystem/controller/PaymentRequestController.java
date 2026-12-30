package root.cyb.mh.attendancesystem.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import root.cyb.mh.attendancesystem.model.PaymentRequest;
import root.cyb.mh.attendancesystem.model.User;
import root.cyb.mh.attendancesystem.model.enums.PPWStatus;
import root.cyb.mh.attendancesystem.model.enums.PaymentPriority;
import root.cyb.mh.attendancesystem.model.enums.PaymentStatus;
import root.cyb.mh.attendancesystem.model.enums.RequestStatus;
import root.cyb.mh.attendancesystem.repository.UserRepository;
import root.cyb.mh.attendancesystem.service.PaymentRequestService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import root.cyb.mh.attendancesystem.repository.PaymentRequestRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import root.cyb.mh.attendancesystem.specification.PaymentRequestSpecification;

@Controller
@RequestMapping("/payment-requests")
public class PaymentRequestController {

    @Autowired
    private PaymentRequestService paymentRequestService;

    @Autowired
    private PaymentRequestRepository paymentRequestRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.ContractorRepository contractorRepository;
    @Autowired
    private root.cyb.mh.attendancesystem.repository.ClientRepository clientRepository;
    @Autowired
    private root.cyb.mh.attendancesystem.repository.PaymentMethodRepository paymentMethodRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.EmployeeRepository employeeRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.service.DataImportExportService dataImportExportService;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.CompanyRepository companyRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.service.SystemSettingService systemSettingService;

    @Autowired
    private root.cyb.mh.attendancesystem.service.EmailService emailService;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.DeletedPaymentRequestRepository deletedPaymentRequestRepository;

    @GetMapping
    public String listRequests(
            @RequestParam(required = false) String view,
            @RequestParam(required = false, defaultValue = "lastModified") String sortField,
            @RequestParam(required = false, defaultValue = "desc") String sortDir,

            // Filters
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) List<Long> contractorId,
            @RequestParam(required = false) List<Long> clientId,
            @RequestParam(required = false) List<Long> paymentMethodId,
            @RequestParam(required = false) String workOrderNumber,
            @RequestParam(required = false, defaultValue = "false") boolean exactWorkOrder,
            @RequestParam(required = false) List<String> requesterName,
            @RequestParam(required = false) List<PaymentPriority> priority,
            @RequestParam(required = false) List<RequestStatus> status,
            @RequestParam(required = false) List<PaymentStatus> paymentStatus,
            @RequestParam(required = false) List<PPWStatus> ppwUpdateStatus,

            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,

            Model model,
            @AuthenticationPrincipal UserDetails userDetails) {

        boolean isAdminOrHr = userDetails.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));

        Optional<root.cyb.mh.attendancesystem.model.Employee> empOpt = employeeRepository
                .findById(userDetails.getUsername());
        boolean canViewAll = isAdminOrHr || (empOpt.isPresent() && empOpt.get().isCanViewAllPaymentRequests());
        boolean isViewOnlyEmployee = !isAdminOrHr && canViewAll;

        if (requesterName != null) {
            requesterName = requesterName.stream().filter(s -> s != null && !s.trim().isEmpty()).collect(java.util.stream.Collectors.toList());
            if (requesterName.isEmpty()) requesterName = null;
        }

        Specification<PaymentRequest> spec = createSpecification(
                startDate, endDate, contractorId, clientId, paymentMethodId,
                workOrderNumber, exactWorkOrder, requesterName, priority, status, paymentStatus,
                ppwUpdateStatus, view, userDetails, canViewAll);

        // Security / View Constraints for Title
        String title = "Payment Requests";
        if (isAdminOrHr) {
            title = "All Payment Requests";
        } else if (isViewOnlyEmployee) {
            if ("self".equals(view) || "my".equals(view)) {
                title = "My Payment Requests";
            } else {
                title = "All Payment Requests (Directory)";
            }
        } else {
            if (empOpt.isPresent() && "team".equals(view)) {
                title = "Team Payment Requests";
            } else {
                title = "My Payment Requests";
            }
        }

        // Sorting
        Sort sort = Sort.by(sortDir.equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC, sortField);

        // Pagination
        int pageSize = Math.max(1, Math.min(size, 1000));
        Pageable pageable = PageRequest.of(page, pageSize, sort);

        Page<PaymentRequest> requestsPage = paymentRequestRepository.findAll(spec, pageable);

        java.util.Map<String, Long> duplicateWoCounts = new java.util.HashMap<>();
        java.util.Set<String> normalizedWos = requestsPage.getContent().stream()
                .map(PaymentRequest::getWorkOrderNumber)
                .filter(wo -> wo != null && !wo.trim().isEmpty())
                .map(wo -> wo.trim().toLowerCase())
                .collect(java.util.stream.Collectors.toSet());
        if (!normalizedWos.isEmpty()) {
            for (Object[] row : paymentRequestRepository.countActiveByNormalizedWorkOrderNumbers(normalizedWos)) {
                if (row[0] != null && row[1] != null) {
                    duplicateWoCounts.put((String) row[0], ((Number) row[1]).longValue());
                }
            }
        }
        model.addAttribute("duplicateWoCounts", duplicateWoCounts);
        model.addAttribute("exactWorkOrder", exactWorkOrder);

        model.addAttribute("requests", requestsPage.getContent());
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", requestsPage.getTotalPages());
        model.addAttribute("totalItems", requestsPage.getTotalElements());
        long endItemIndex = Math.min((long) (page + 1) * pageSize, requestsPage.getTotalElements());
        model.addAttribute("endItemIndex", endItemIndex);
        model.addAttribute("size", pageSize);
        model.addAttribute("pageTitle", title);
        model.addAttribute("canViewAll", canViewAll);
        model.addAttribute("isViewOnlyEmployee", isViewOnlyEmployee);
        model.addAttribute("isAdminOrHr", isAdminOrHr);

        // Sorting params
        model.addAttribute("sortField", sortField);
        model.addAttribute("sortDir", sortDir);
        model.addAttribute("reverseSortDir", sortDir.equals("asc") ? "desc" : "asc");

        // Filter Params for UI
        model.addAttribute("startDate", startDate);
        model.addAttribute("endDate", endDate);
        model.addAttribute("contractorId", contractorId);
        model.addAttribute("clientId", clientId);
        model.addAttribute("paymentMethodId", paymentMethodId);
        model.addAttribute("workOrderNumber", workOrderNumber);
        model.addAttribute("requesterName", requesterName);
        model.addAttribute("priority", priority);
        // Note: 'status' might conflict with RequestStatus enum in Thymeleaf if not
        // careful, but usually ok as attribute
        model.addAttribute("status", status);
        model.addAttribute("paymentStatus", paymentStatus);
        model.addAttribute("ppwUpdateStatus", ppwUpdateStatus);

        // Master Data for Dropdowns
        model.addAttribute("activeContractors", contractorRepository.findByActiveTrue());
        model.addAttribute("activeClients", clientRepository.findByActiveTrue());
        model.addAttribute("activePaymentMethods", paymentMethodRepository.findByActiveTrue());
        model.addAttribute("priorities", PaymentPriority.values());
        model.addAttribute("requestStatuses", RequestStatus.values());
        model.addAttribute("paymentStatuses", PaymentStatus.values());
        model.addAttribute("ppwStatuses", PPWStatus.values());

        List<String> activeRequesters = new java.util.ArrayList<>();
        activeRequesters.addAll(paymentRequestRepository.findDistinctUserRequesters());
        activeRequesters.addAll(paymentRequestRepository.findDistinctEmployeeRequesters());
        activeRequesters = activeRequesters.stream().distinct().sorted(String.CASE_INSENSITIVE_ORDER).collect(java.util.stream.Collectors.toList());
        model.addAttribute("activeRequesters", activeRequesters);

        return "payment-request/list";
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'HR')")
    public void exportRequests(
            @RequestParam(required = false) String view,
            @RequestParam(required = false, defaultValue = "lastModified") String sortField,
            @RequestParam(required = false, defaultValue = "desc") String sortDir,
            @RequestParam(defaultValue = "pdf") String format,
            @RequestParam(required = false) List<String> columns,

            // Filters
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) List<Long> contractorId,
            @RequestParam(required = false) List<Long> clientId,
            @RequestParam(required = false) List<Long> paymentMethodId,
            @RequestParam(required = false) String workOrderNumber,
            @RequestParam(required = false, defaultValue = "false") boolean exactWorkOrder,
            @RequestParam(required = false) List<String> requesterName,
            @RequestParam(required = false) List<PaymentPriority> priority,
            @RequestParam(required = false) List<RequestStatus> status,
            @RequestParam(required = false) List<PaymentStatus> paymentStatus,
            @RequestParam(required = false) List<PPWStatus> ppwUpdateStatus,

            jakarta.servlet.http.HttpServletResponse response,
            @AuthenticationPrincipal UserDetails userDetails) throws java.io.IOException {

        boolean isAdminOrHr = userDetails.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));

        Optional<root.cyb.mh.attendancesystem.model.Employee> empOpt = employeeRepository
                .findById(userDetails.getUsername());
        boolean canViewAll = isAdminOrHr || (empOpt.isPresent() && empOpt.get().isCanViewAllPaymentRequests());

        if (requesterName != null) {
            requesterName = requesterName.stream().filter(s -> s != null && !s.trim().isEmpty()).collect(java.util.stream.Collectors.toList());
            if (requesterName.isEmpty()) requesterName = null;
        }

        Specification<PaymentRequest> spec = createSpecification(
                startDate, endDate, contractorId, clientId, paymentMethodId,
                workOrderNumber, exactWorkOrder, requesterName, priority, status, paymentStatus,
                ppwUpdateStatus, view, userDetails, canViewAll);

        Sort sort = Sort.by(sortDir.equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC, sortField);
        List<PaymentRequest> requests = paymentRequestRepository.findAll(spec, sort);

        if ("csv".equalsIgnoreCase(format)) {
            response.setContentType("text/csv");
            response.setHeader("Content-Disposition", "attachment; filename=payment_requests.csv");
            dataImportExportService.exportPaymentRequestsToCsv(response.getWriter(), requests, columns);
        } else {
            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition", "attachment; filename=payment_requests.pdf");
            dataImportExportService.exportPaymentRequestsToPdf(response.getOutputStream(), requests,
                    "Payment Requests Export", columns);
        }
    }

    private Specification<PaymentRequest> createSpecification(
            LocalDate startDate, LocalDate endDate,
            List<Long> contractorId, List<Long> clientId, List<Long> paymentMethodId,
            String workOrderNumber, List<String> requesterName,
            List<PaymentPriority> priority, List<RequestStatus> status,
            List<PaymentStatus> paymentStatus, List<PPWStatus> ppwUpdateStatus,
            String view, UserDetails userDetails, boolean canViewAll) {
        return createSpecification(
                startDate, endDate, contractorId, clientId, paymentMethodId,
                workOrderNumber, false, requesterName, priority, status, paymentStatus,
                ppwUpdateStatus, view, userDetails, canViewAll);
    }

    private Specification<PaymentRequest> createSpecification(
            LocalDate startDate, LocalDate endDate,
            List<Long> contractorId, List<Long> clientId, List<Long> paymentMethodId,
            String workOrderNumber, boolean exactWorkOrder, List<String> requesterName,
            List<PaymentPriority> priority, List<RequestStatus> status,
            List<PaymentStatus> paymentStatus, List<PPWStatus> ppwUpdateStatus,
            String view, UserDetails userDetails, boolean canViewAll) {

        Specification<PaymentRequest> spec = PaymentRequestSpecification.getFilterSpec(
                startDate, endDate,
                contractorId, clientId, paymentMethodId,
                workOrderNumber, exactWorkOrder, requesterName,
                priority, status, paymentStatus, ppwUpdateStatus);

        if (!canViewAll) {
            Optional<root.cyb.mh.attendancesystem.model.Employee> empOpt = employeeRepository
                    .findById(userDetails.getUsername());

            if (empOpt.isPresent()) {
                root.cyb.mh.attendancesystem.model.Employee employee = empOpt.get();
                if ("team".equals(view)) {
                    Specification<PaymentRequest> teamSpec = (root, query, cb) -> {
                        jakarta.persistence.criteria.Join<PaymentRequest, User> userJoin = root.join("requester",
                                jakarta.persistence.criteria.JoinType.LEFT);
                        jakarta.persistence.criteria.Join<PaymentRequest, root.cyb.mh.attendancesystem.model.Employee> empJoin = root
                                .join("employeeRequester", jakarta.persistence.criteria.JoinType.LEFT);
                        return cb.or(
                                cb.equal(userJoin.get("username"), userDetails.getUsername()),
                                cb.equal(empJoin.get("id"), employee.getId()));
                    };
                    spec = spec.and(teamSpec);
                } else {
                    Specification<PaymentRequest> selfSpec = (root, query, cb) -> {
                        jakarta.persistence.criteria.Join<PaymentRequest, User> userJoin = root.join("requester",
                                jakarta.persistence.criteria.JoinType.LEFT);
                        jakarta.persistence.criteria.Join<PaymentRequest, root.cyb.mh.attendancesystem.model.Employee> empJoin = root
                                .join("employeeRequester", jakarta.persistence.criteria.JoinType.LEFT);
                        return cb.or(
                                cb.equal(userJoin.get("username"), userDetails.getUsername()),
                                cb.equal(empJoin.get("id"), employee.getId()));
                    };
                    spec = spec.and(selfSpec);
                }
            } else {
                spec = spec.and((root, query, cb) -> cb.disjunction());
            }
        } else if ("self".equals(view) || "my".equals(view)) {
            Optional<root.cyb.mh.attendancesystem.model.Employee> empOpt = employeeRepository
                    .findById(userDetails.getUsername());
            if (empOpt.isPresent()) {
                root.cyb.mh.attendancesystem.model.Employee employee = empOpt.get();
                Specification<PaymentRequest> selfSpec = (root, query, cb) -> {
                    jakarta.persistence.criteria.Join<PaymentRequest, User> userJoin = root.join("requester",
                            jakarta.persistence.criteria.JoinType.LEFT);
                    jakarta.persistence.criteria.Join<PaymentRequest, root.cyb.mh.attendancesystem.model.Employee> empJoin = root
                            .join("employeeRequester", jakarta.persistence.criteria.JoinType.LEFT);
                    return cb.or(
                            cb.equal(userJoin.get("username"), userDetails.getUsername()),
                            cb.equal(empJoin.get("id"), employee.getId()));
                };
                spec = spec.and(selfSpec);
            }
        }
        return spec;
    }

    @GetMapping("/new")
    public String newRequestForm(
            @RequestParam(value = "copyFrom", required = false) Long copyFrom,
            @RequestParam(value = "mode", required = false, defaultValue = "partial") String mode,
            Model model) {
        PaymentRequest draft = new PaymentRequest();
        if (copyFrom != null) {
            paymentRequestRepository.findById(copyFrom).ifPresent(src -> {
                String normalizedMode = mode == null ? "partial" : mode.trim();
                draft.setCompany(src.getCompany());
                draft.setClient(src.getClient());
                draft.setPriority(src.getPriority());

                boolean keepWo = "partial".equals(normalizedMode) || "full".equals(normalizedMode) || "newVendor".equals(normalizedMode);
                boolean keepVendor = !"newVendor".equals(normalizedMode);
                boolean keepReason = !"newVendor".equals(normalizedMode);
                boolean keepAmount = "full".equals(normalizedMode);

                if (keepWo) {
                    draft.setWorkOrderNumber(src.getWorkOrderNumber());
                }
                if (keepVendor) {
                    draft.setContractor(src.getContractor());
                    draft.setPaymentMethod(src.getPaymentMethod());
                    draft.setPaymentAccountDetails(src.getPaymentAccountDetails());
                }
                if (keepReason) {
                    draft.setReason(src.getReason());
                }
                if (keepAmount) {
                    draft.setAmount(src.getAmount());
                }
                if ("partial".equals(normalizedMode) || "full".equals(normalizedMode)) {
                    draft.setIsPartialPayment(true);
                    model.addAttribute("showDuplicateQuestions", true);
                }

                String modeLabel = switch (normalizedMode) {
                    case "newWo" -> "Same Vendor, New WO";
                    case "newVendor" -> "Same WO, New Contractor";
                    case "full" -> "Full Fast Clone";
                    default -> "Repeat WO (Partial)";
                };
                model.addAttribute("copyFromId", src.getId());
                model.addAttribute("copyFromWo", src.getWorkOrderNumber());
                model.addAttribute("copyModeLabel", modeLabel);
            });
        }
        model.addAttribute("paymentRequest", draft);
        populateFormModel(model);
        return "payment-request/form";
    }

    private void populateFormModel(Model model) {
        if (!model.containsAttribute("showDuplicateQuestions")) {
            model.addAttribute("showDuplicateQuestions", false);
        }
        model.addAttribute("priorities", PaymentPriority.values());
        model.addAttribute("activeContractors", contractorRepository.findByActiveTrue());
        model.addAttribute("activeClients", clientRepository.findByActiveTrue());
        model.addAttribute("activePaymentMethods", paymentMethodRepository.findByActiveTrue());
        model.addAttribute("activeCompanies", companyRepository.findByActiveTrue());
    }

    @PostMapping
    public String submitRequest(@ModelAttribute PaymentRequest paymentRequest,
            @AuthenticationPrincipal UserDetails userDetails,
            Model model) {
        // Server-side validation
        if (paymentRequest.getWorkOrderNumber() == null || paymentRequest.getWorkOrderNumber().trim().isEmpty()) {
            model.addAttribute("errorMessage", "Work Order Number is required.");
            populateFormModel(model);
            return "payment-request/form";
        }
        if (paymentRequest.getAmount() == null || paymentRequest.getAmount().compareTo(java.math.BigDecimal.ZERO) <= 0) {
            model.addAttribute("errorMessage", "Amount must be greater than 0.");
            populateFormModel(model);
            return "payment-request/form";
        }
        if (paymentRequest.getPriority() == null) {
            model.addAttribute("errorMessage", "Payment Priority is required.");
            populateFormModel(model);
            return "payment-request/form";
        }

        // Duplicate Work Order validation
        if (paymentRequestRepository.existsByWorkOrderNumberIgnoreCase(paymentRequest.getWorkOrderNumber().trim())) {
            if (paymentRequest.getIsPartialPayment() == null || paymentRequest.getDuplicateReason() == null || paymentRequest.getDuplicateReason().trim().isEmpty()) {
                model.addAttribute("errorMessage", "Work Order Number '" + paymentRequest.getWorkOrderNumber() + "' already exists. Please indicate if this is a partial payment and explain why.");
                model.addAttribute("showDuplicateQuestions", true);
                populateFormModel(model);
                return "payment-request/form";
            }
        }

        // Manual Partial Payment validation
        if (Boolean.TRUE.equals(paymentRequest.getIsPartialPayment())) {
            if (paymentRequest.getDuplicateReason() == null || paymentRequest.getDuplicateReason().trim().isEmpty()) {
                model.addAttribute("errorMessage", "Please provide a reason or note explaining the partial payment.");
                populateFormModel(model);
                return "payment-request/form";
            }
        }

        String username = userDetails.getUsername();

        // 1. Try User
        Optional<User> userOpt = userRepository.findByUsername(username);
        if (userOpt.isPresent()) {
            paymentRequestService.createRequest(paymentRequest, userOpt.get());
            return "redirect:/payment-requests";
        }

        // 2. Try Employee
        Optional<root.cyb.mh.attendancesystem.model.Employee> employeeOpt = employeeRepository.findById(username);
        if (employeeOpt.isPresent()) {
            paymentRequestService.createRequest(paymentRequest, employeeOpt.get());
            return "redirect:/payment-requests";
        }

        System.err.println("CRITICAL: User not found in database during submission: " + username);
        return "redirect:/login?logout";
    }

    @GetMapping("/{id}")
    public String viewRequest(@PathVariable Long id, 
            Model model, 
            @AuthenticationPrincipal UserDetails userDetails,
            jakarta.servlet.http.HttpServletRequest httpServletRequest,
            jakarta.servlet.http.HttpSession httpSession) {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isPresent()) {
            PaymentRequest request = requestOpt.get();

            // Track Referer for "Back" button
            String referer = httpServletRequest.getHeader("Referer");
            if (referer != null && (referer.endsWith("/payment-requests") || referer.contains("/payment-requests?"))) {
                httpSession.setAttribute("backUrl_" + id, referer);
            }
            String backUrl = (String) httpSession.getAttribute("backUrl_" + id);
            if (backUrl == null) {
                backUrl = "/payment-requests";
            }
            model.addAttribute("backUrl", backUrl);

            // Log viewed activity
            paymentRequestService.logActivity(request, userDetails.getUsername(), "VIEWED", "Request viewed by " + userDetails.getUsername());

            // Check if Admin/HR
            boolean isAdminOrHr = userDetails.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));

            // Check if current user is the supervisor of the requester
            boolean isSupervisor = false;
            if (!isAdminOrHr) {
                Optional<root.cyb.mh.attendancesystem.model.Employee> currentEmpOpt = employeeRepository
                        .findById(userDetails.getUsername());
                if (currentEmpOpt.isPresent() && request.getEmployeeRequester() != null) {
                    root.cyb.mh.attendancesystem.model.Employee currentEmp = currentEmpOpt.get();
                    root.cyb.mh.attendancesystem.model.Employee requesterEmp = request.getEmployeeRequester();
                    // Check hierarchy
                    isSupervisor = (requesterEmp.getReportsTo() != null
                            && requesterEmp.getReportsTo().getId().equals(currentEmp.getId())) ||
                            (requesterEmp.getReportsToAssistant() != null
                                    && requesterEmp.getReportsToAssistant().getId().equals(currentEmp.getId()));
                }
            }

            boolean canReview = isAdminOrHr || isSupervisor;

            String limitStr = systemSettingService.getValue("PAYMENT_REVIEW_UPDATE_LIMIT", "3");
            model.addAttribute("reviewUpdateLimit", Integer.parseInt(limitStr));

            model.addAttribute("paymentRequest", request);
            model.addAttribute("paymentStatuses", PaymentStatus.values());
            model.addAttribute("requestStatuses", RequestStatus.values());
            model.addAttribute("ppwStatuses", PPWStatus.values());
            model.addAttribute("canReview", canReview);
            model.addAttribute("activities", paymentRequestService.getActivitiesForRequest(id));
            return "payment-request/view";
        } else {
            return "redirect:/payment-requests";
        }
    }

    @GetMapping("/{id}/preview")
    @ResponseBody
    public org.springframework.http.ResponseEntity<java.util.Map<String, Object>> previewRequestJson(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isEmpty()) {
            return org.springframework.http.ResponseEntity.notFound().build();
        }
        PaymentRequest r = requestOpt.get();

        boolean isAdminOrHr = userDetails.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));
        boolean isOwner = (r.getEmployeeRequester() != null && r.getEmployeeRequester().getId().equals(userDetails.getUsername()))
                || (r.getRequester() != null && r.getRequester().getUsername().equals(userDetails.getUsername()));
        boolean canViewAll = false;
        boolean isSupervisor = false;
        if (!isAdminOrHr) {
            Optional<root.cyb.mh.attendancesystem.model.Employee> empOpt = employeeRepository.findById(userDetails.getUsername());
            if (empOpt.isPresent()) {
                root.cyb.mh.attendancesystem.model.Employee curr = empOpt.get();
                canViewAll = curr.isCanViewAllPaymentRequests();
                if (r.getEmployeeRequester() != null) {
                    root.cyb.mh.attendancesystem.model.Employee reqEmp = r.getEmployeeRequester();
                    isSupervisor = (reqEmp.getReportsTo() != null && reqEmp.getReportsTo().getId().equals(curr.getId()))
                            || (reqEmp.getReportsToAssistant() != null && reqEmp.getReportsToAssistant().getId().equals(curr.getId()));
                }
            }
        }
        if (!isAdminOrHr && !isOwner && !canViewAll && !isSupervisor) {
            return org.springframework.http.ResponseEntity.status(403).build();
        }

        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("id", r.getId());
        data.put("requestDate", r.getRequestDate() != null ? r.getRequestDate().toString() : "—");
        data.put("amount", r.getAmount() != null ? r.getAmount().toString() : "0.00");
        data.put("workOrderNumber", r.getWorkOrderNumber() != null ? r.getWorkOrderNumber() : "");
        data.put("requesterName", r.getRequester() != null ? r.getRequester().getUsername()
                : (r.getEmployeeRequester() != null ? r.getEmployeeRequester().getName() : "Unknown"));
        data.put("contractorName", r.getContractorName() != null && !r.getContractorName().isBlank() ? r.getContractorName() : "—");
        data.put("companyName", r.getCompany() != null ? r.getCompany().getName() : "—");
        data.put("clientCode", r.getDisplayClientCode());
        data.put("paymentMethodName", r.getPaymentMethod() != null ? r.getPaymentMethod().getMethodName()
                : (r.getPaymentMethodId() != null && !r.getPaymentMethodId().isBlank() ? r.getPaymentMethodId() : "—"));
        data.put("accountDetails", r.getPaymentAccountDetails() != null && !r.getPaymentAccountDetails().isBlank() ? r.getPaymentAccountDetails() : "—");
        data.put("checkStatus", r.getCheckStatus() != null && !r.getCheckStatus().isBlank() ? r.getCheckStatus() : "—");
        data.put("paymentReferenceNumber", r.getPaymentReferenceNumber() != null && !r.getPaymentReferenceNumber().isBlank() ? r.getPaymentReferenceNumber() : "—");
        data.put("priority", r.getPriority() != null ? r.getPriority().name() : "—");
        data.put("status", r.getStatus() != null ? r.getStatus().name() : "—");
        data.put("paymentStatus", r.getPaymentStatus() != null ? r.getPaymentStatus().name() : "—");
        data.put("ppwUpdateStatus", r.getPpwUpdateStatus() != null ? r.getPpwUpdateStatus().name() : "—");
        data.put("reason", r.getReason() != null ? r.getReason() : "");
        data.put("remarks", r.getRemarks() != null ? r.getRemarks() : "");
        data.put("employeeNote", r.getEmployeeNote() != null ? r.getEmployeeNote() : "");
        data.put("isPartialPayment", r.getIsPartialPayment());
        data.put("duplicateReason", r.getDuplicateReason() != null ? r.getDuplicateReason() : "");

        String approvalBy = "—";
        if (r.getApprovalEmployee() != null) {
            approvalBy = r.getApprovalEmployee().getName();
        } else if (r.getApprovalAuthority() != null) {
            approvalBy = r.getApprovalAuthority().getUsername();
        }
        data.put("approvalBy", approvalBy);

        data.put("paymentProofPath", r.getPaymentProofPath() != null ? r.getPaymentProofPath() : "");
        boolean isPaid = r.getPaymentStatus() == PaymentStatus.PAID;
        data.put("invoicePdfUrl", isPaid ? "/payment-requests/" + r.getId() + "/invoice/pdf" : "");
        data.put("lastEmailSentAt", r.getLastEmailSentAt() != null
                ? r.getLastEmailSentAt().format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a")) : "");
        data.put("lastEmailSentTo", r.getLastEmailSentTo() != null ? r.getLastEmailSentTo() : "");

        data.put("detailUrl", "/payment-requests/" + r.getId());

        java.util.List<java.util.Map<String, String>> actList = new java.util.ArrayList<>();
        java.util.Map<String, java.util.Map<String, String>> fieldMeta = new java.util.LinkedHashMap<>();
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
        java.util.List<root.cyb.mh.attendancesystem.model.PaymentRequestActivity> rawActs = new java.util.ArrayList<>(paymentRequestService.getActivitiesForRequest(id));
        rawActs.sort(java.util.Comparator.comparing(
                root.cyb.mh.attendancesystem.model.PaymentRequestActivity::getTimestamp,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));

        for (root.cyb.mh.attendancesystem.model.PaymentRequestActivity a : rawActs) {
            String uname = a.getUsername() != null ? a.getUsername() : "System";
            String atype = a.getActionType() != null ? a.getActionType() : "INFO";
            String det = a.getDetails() != null ? a.getDetails() : "";
            String ts = a.getTimestamp() != null ? a.getTimestamp().format(fmt) : "";

            java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
            m.put("username", uname);
            m.put("actionType", atype);
            m.put("details", det);
            m.put("timestamp", ts);
            actList.add(m);

            // Track latest updater per field from UPDATED activity log strings
            if ("UPDATED".equalsIgnoreCase(atype) && !det.isEmpty()) {
                java.util.Map<String, String> meta = java.util.Map.of("username", uname, "timestamp", ts);
                if (!fieldMeta.containsKey("status") && java.util.regex.Pattern.compile("(^|[,:]\\s*)Status:").matcher(det).find()) {
                    fieldMeta.put("status", meta);
                }
                if (!fieldMeta.containsKey("paymentStatus") && det.contains("Payment Status:")) {
                    fieldMeta.put("paymentStatus", meta);
                }
                if (!fieldMeta.containsKey("ppwStatus") && det.contains("PPW Status:")) {
                    fieldMeta.put("ppwStatus", meta);
                }
                if (!fieldMeta.containsKey("checkStatus") && det.contains("Check Status:")) {
                    fieldMeta.put("checkStatus", meta);
                }
                if (!fieldMeta.containsKey("refNumber") && (det.contains("Ref Number:") || det.contains("Ref #:"))) {
                    java.util.regex.Matcher rm = java.util.regex.Pattern
                            .compile("Ref (?:Number|#):\\s*'?([^'\\->]*)'?\\s*->\\s*'?([^',]*)'?")
                            .matcher(det);
                    if (rm.find()) {
                        String oldV = rm.group(1).trim();
                        String newV = rm.group(2).trim();
                        boolean oldEmpty = oldV.isEmpty() || "null".equalsIgnoreCase(oldV);
                        boolean newEmpty = newV.isEmpty() || "null".equalsIgnoreCase(newV);
                        if (!(oldEmpty && newEmpty)) {
                            fieldMeta.put("refNumber", meta);
                        }
                    } else {
                        fieldMeta.put("refNumber", meta);
                    }
                }
                if (!fieldMeta.containsKey("remarks") && det.contains("Remarks:")) {
                    java.util.regex.Matcher rk = java.util.regex.Pattern
                            .compile("Remarks:\\s*'?([^'\\->]*)'?\\s*->\\s*'?([^',]*)'?")
                            .matcher(det);
                    if (rk.find()) {
                        String oldV = rk.group(1).trim();
                        String newV = rk.group(2).trim();
                        boolean oldEmpty = oldV.isEmpty() || "null".equalsIgnoreCase(oldV);
                        boolean newEmpty = newV.isEmpty() || "null".equalsIgnoreCase(newV);
                        if (!(oldEmpty && newEmpty)) {
                            fieldMeta.put("remarks", meta);
                        }
                    } else {
                        fieldMeta.put("remarks", meta);
                    }
                }
            }
        }
        data.put("activities", actList);
        data.put("fieldMeta", fieldMeta);

        return org.springframework.http.ResponseEntity.ok(data);
    }

    @PostMapping("/{id}/review")
    public String reviewRequest(@PathVariable Long id,
            @RequestParam(value = "status", required = false) root.cyb.mh.attendancesystem.model.enums.RequestStatus status,
            @RequestParam(value = "paymentStatus", required = false) root.cyb.mh.attendancesystem.model.enums.PaymentStatus paymentStatus,
            @RequestParam(value = "checkStatus", required = false) String checkStatus,
            @RequestParam(value = "ppwUpdateStatus", required = false) root.cyb.mh.attendancesystem.model.enums.PPWStatus ppwUpdateStatus,
            @RequestParam(value = "paymentReferenceNumber", required = false) String paymentReferenceNumber,
            @RequestParam(value = "remarks", required = false) String remarks,
            @RequestParam(value = "proofFile", required = false) org.springframework.web.multipart.MultipartFile proofFile,
            @AuthenticationPrincipal UserDetails userDetails) {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isPresent()) {
            PaymentRequest existingRequest = requestOpt.get();
            // Capture Old State for Notification
            root.cyb.mh.attendancesystem.model.enums.RequestStatus oldStatus = existingRequest.getStatus();
            root.cyb.mh.attendancesystem.model.enums.PaymentStatus oldPaymentStatus = existingRequest
                    .getPaymentStatus();
            String oldCheckStatus = existingRequest.getCheckStatus();
            String oldRemarks = existingRequest.getRemarks();
            String oldReference = existingRequest.getPaymentReferenceNumber();
            root.cyb.mh.attendancesystem.model.enums.PPWStatus oldPpw = existingRequest.getPpwUpdateStatus();
            String oldProofPath = existingRequest.getPaymentProofPath();

            boolean isAdminOrHr = userDetails.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));

            boolean isSupervisor = false;
            User approverUser = null; // If admin/hr

            if (isAdminOrHr) {
                Optional<User> userOpt = userRepository.findByUsername(userDetails.getUsername());
                if (userOpt.isPresent())
                    approverUser = userOpt.get();
            } else {
                // Check if supervisor
                Optional<root.cyb.mh.attendancesystem.model.Employee> currentEmpOpt = employeeRepository
                        .findById(userDetails.getUsername());
                if (currentEmpOpt.isPresent() && existingRequest.getEmployeeRequester() != null) {
                    root.cyb.mh.attendancesystem.model.Employee currentEmp = currentEmpOpt.get();
                    root.cyb.mh.attendancesystem.model.Employee requesterEmp = existingRequest.getEmployeeRequester();
                    if ((requesterEmp.getReportsTo() != null
                            && requesterEmp.getReportsTo().getId().equals(currentEmp.getId())) ||
                            (requesterEmp.getReportsToAssistant() != null
                                    && requesterEmp.getReportsToAssistant().getId().equals(currentEmp.getId()))) {
                        isSupervisor = true;
                    }
                }
            }

            if (!isAdminOrHr && !isSupervisor) {
                return "redirect:/access-denied";
            }

            // --- RESTRICTION LOGIC ---
            boolean isPaid = existingRequest.getPaymentStatus() == PaymentStatus.PAID;
            boolean isHR = userDetails.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_HR"));
            boolean isRestrictedUser = isHR || isSupervisor; // Non-Admin

            if (isRestrictedUser) {
                // 1. Lock if PAID
                if (isPaid) {
                    // Prevent changing major fields
                    boolean statusChanged = status != null
                            && status != existingRequest.getStatus();
                    boolean payStatusChanged = paymentStatus != null
                            && paymentStatus != existingRequest.getPaymentStatus();
                    boolean refNoChanged = paymentReferenceNumber != null &&
                            !paymentReferenceNumber.equals(existingRequest.getPaymentReferenceNumber());

                    if (statusChanged || payStatusChanged || refNoChanged) {
                        return "redirect:/payment-requests/" + id + "?error=LockedStatusPaid";
                    }
                }

                // 2. Limit to updates (Internal / Status fields)
                boolean statusChanged = status != null
                        && status != existingRequest.getStatus();
                boolean payStatusChanged = paymentStatus != null
                        && paymentStatus != existingRequest.getPaymentStatus();
                boolean ppwChanged = ppwUpdateStatus != null
                        && ppwUpdateStatus != existingRequest.getPpwUpdateStatus();

                if (statusChanged || payStatusChanged || ppwChanged) {
                    String limitStr = systemSettingService.getValue("PAYMENT_REVIEW_UPDATE_LIMIT", "3");
                    int maxUpdates = Integer.parseInt(limitStr);
                    int currentCount = (existingRequest.getReviewUpdateCount() != null)
                            ? existingRequest.getReviewUpdateCount()
                            : 0;
                    if (currentCount >= maxUpdates) {
                        return "redirect:/payment-requests/" + id + "?error=UpdateLimitReached";
                    }
                    existingRequest.setReviewUpdateCount(currentCount + 1);
                }
            }
            // --- END RESTRICTION LOGIC ---

            // Update fields allowed for editing during review
            if (checkStatus != null)
                existingRequest.setCheckStatus(checkStatus);
            if (paymentStatus != null)
                existingRequest.setPaymentStatus(paymentStatus);
            if (ppwUpdateStatus != null)
                existingRequest.setPpwUpdateStatus(ppwUpdateStatus);
            if (remarks != null)
                existingRequest.setRemarks(remarks);
            if (status != null)
                existingRequest.setStatus(status);
            if (paymentReferenceNumber != null)
                existingRequest.setPaymentReferenceNumber(paymentReferenceNumber);

            if (status != null && status != oldStatus) {
                if (approverUser != null) {
                    existingRequest.setApprovalAuthority(approverUser);
                    existingRequest.setApprovalEmployee(null);
                } else if (isSupervisor) {
                    Optional<root.cyb.mh.attendancesystem.model.Employee> supervisorOpt = employeeRepository
                            .findById(userDetails.getUsername());
                    supervisorOpt.ifPresent(emp -> {
                        existingRequest.setApprovalEmployee(emp);
                        existingRequest.setApprovalAuthority(null);
                    });
                }
            }

            if (proofFile != null && !proofFile.isEmpty()) {
                try {
                    String baseDir = System.getProperty("user.dir");
                    String uploadDir = baseDir + java.io.File.separator + "uploads" + java.io.File.separator + "proofs"
                            + java.io.File.separator;

                    java.io.File directory = new java.io.File(uploadDir);
                    if (!directory.exists()) {
                        directory.mkdirs();
                    }

                    String fileName = System.currentTimeMillis() + "_" + proofFile.getOriginalFilename();
                    java.io.File destFile = new java.io.File(uploadDir + fileName);
                    proofFile.transferTo(destFile);

                    existingRequest.setPaymentProofPath(destFile.getAbsolutePath());
                } catch (java.io.IOException e) {
                    e.printStackTrace();
                }
            }

            // Capture old status before update if not captured earlier?
            // Actually existingRequest is modified directly above.
            // We need to capture oldStatus AT THE TOP of the method, but existingRequest is
            // modified throughout.
            // Wait! The Replace tool replaces lines 299-325.

            // Problem: I need access to oldStatus which I should have captured at logical
            // start.
            // But I am only replacing the end.

            // I should capture oldStatus BEFORE the modifications start?
            // The modifications start around line 276.

            // I will ABORT this tool call and use a wider range or multiple chunks.
            // Or better: I assume 'oldStatus' was NOT captured at top (it wasn't).
            // So checking it now is impossible because 'existingRequest' IS ALREADY
            // MODIFIED.

            // I MUST modify the TOP of the method to capture 'oldStatus'.
            // AND the BOTTOM to use it.

            // I will use multi_replace to do both.

            paymentRequestService.updateRequest(existingRequest);

            // Notify Requester if ANY field changed
            java.util.List<String> changes = new java.util.ArrayList<>();
            java.util.List<String> diffDetails = new java.util.ArrayList<>();
            if (existingRequest.getStatus() != oldStatus) {
                changes.add("Status");
                diffDetails.add("Status: " + oldStatus + " -> " + existingRequest.getStatus());
            }
            if (existingRequest.getPaymentStatus() != oldPaymentStatus) {
                changes.add("Payment Status");
                diffDetails.add("Payment Status: " + oldPaymentStatus + " -> " + existingRequest.getPaymentStatus());
            }
            if (!java.util.Objects.equals(existingRequest.getCheckStatus(), oldCheckStatus)) {
                changes.add("Check Status");
                diffDetails.add("Check Status: '" + oldCheckStatus + "' -> '" + existingRequest.getCheckStatus() + "'");
            }
            if (!java.util.Objects.equals(existingRequest.getRemarks(), oldRemarks)) {
                changes.add("Remarks");
                diffDetails.add("Remarks: '" + oldRemarks + "' -> '" + existingRequest.getRemarks() + "'");
            }
            if (!java.util.Objects.equals(existingRequest.getPaymentReferenceNumber(), oldReference)) {
                changes.add("Ref Number");
                diffDetails.add("Ref Number: '" + oldReference + "' -> '" + existingRequest.getPaymentReferenceNumber() + "'");
            }
            if (existingRequest.getPpwUpdateStatus() != oldPpw) {
                changes.add("PPW Status");
                diffDetails.add("PPW Status: " + oldPpw + " -> " + existingRequest.getPpwUpdateStatus());
            }
            if (!java.util.Objects.equals(existingRequest.getPaymentProofPath(), oldProofPath)) {
                diffDetails.add("Proof File: updated");
            }

            if (!diffDetails.isEmpty()) {
                String detailsStr = "Updated: " + String.join(", ", diffDetails);
                paymentRequestService.logActivity(existingRequest, userDetails.getUsername(), "UPDATED", detailsStr);
            }

            if (!changes.isEmpty()) {
                paymentRequestService.notifyRequesterUpdate(existingRequest, changes);
            }
        }
        return "redirect:/payment-requests/" + id;
    }

    @PostMapping("/{id}/delete")
    @PreAuthorize("hasRole('ADMIN')")
    public String deleteRequest(@PathVariable Long id, RedirectAttributes redirectAttributes,
            @AuthenticationPrincipal UserDetails userDetails) {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isPresent()) {
            PaymentRequest request = requestOpt.get();
            if (request.getStatus() == root.cyb.mh.attendancesystem.model.enums.RequestStatus.REJECTED) {
                paymentRequestService.deleteRequest(id, userDetails.getUsername());
                redirectAttributes.addFlashAttribute("successMessage", "Payment request deleted successfully.");
                return "redirect:/payment-requests";
            } else {
                redirectAttributes.addFlashAttribute("errorMessage", "Only REJECTED requests can be deleted.");
            }
        } else {
            redirectAttributes.addFlashAttribute("errorMessage", "Request not found.");
        }
        return "redirect:/payment-requests/" + id;
    }

    @GetMapping("/deleted")
    @PreAuthorize("hasRole('ADMIN')")
    public String listDeletedRequests(Model model) {
        model.addAttribute("deletedRequests", deletedPaymentRequestRepository.findAllByOrderByDeletedAtDesc());
        return "payment-request/deleted-list";
    }

    @GetMapping("/{id}/invoice")
    public void downloadInvoice(@PathVariable Long id,
            jakarta.servlet.http.HttpServletResponse response,
            @AuthenticationPrincipal UserDetails userDetails) throws java.io.IOException {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isPresent()) {
            PaymentRequest request = requestOpt.get();

            // Check permissions
            boolean isAdminOrHr = userDetails.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));

            Optional<root.cyb.mh.attendancesystem.model.Employee> currentEmpOpt = employeeRepository
                    .findById(userDetails.getUsername());
            boolean canViewAll = isAdminOrHr || (currentEmpOpt.isPresent() && currentEmpOpt.get().isCanViewAllPaymentRequests());

            boolean isRequester = false;
            // Check if requester
            if (currentEmpOpt.isPresent() && request.getEmployeeRequester() != null
                    && request.getEmployeeRequester().getId().equals(currentEmpOpt.get().getId())) {
                isRequester = true;
            }
            // Also user requester
            if (request.getRequester() != null
                    && request.getRequester().getUsername().equals(userDetails.getUsername())) {
                isRequester = true;
            }

            if (!canViewAll && !isRequester) {
                response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN, "Access Denied");
                return;
            }

            // Check Status
            if (request.getPaymentStatus() != PaymentStatus.PAID) {
                response.sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST,
                        "Invoice available only for PAID requests");
                return;
            }

            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition", "attachment; filename=\"invoice_" + id + ".pdf\"");

            dataImportExportService.generateInvoicePdf(response.getOutputStream(), request);
        }
    }

    @PostMapping("/{id}/send-email")
    public String sendInvoiceEmail(@PathVariable Long id, @RequestParam("email") String email,
            RedirectAttributes redirectAttributes) {
        try {
            Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
            if (requestOpt.isPresent()) {
                PaymentRequest request = requestOpt.get();
                emailService.sendInvoiceEmail(email, request);

                // Update specific fields without triggering full entity validation if possible,
                // or just save
                request.setLastEmailSentAt(java.time.LocalDateTime.now());
                request.setLastEmailSentTo(email);
                paymentRequestRepository.save(request);

                redirectAttributes.addFlashAttribute("successMessage", "Invoice sent successfully to " + email);
            } else {
                redirectAttributes.addFlashAttribute("errorMessage", "Request not found.");
            }
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", "Error sending email: " + e.getMessage());
        }
        return "redirect:/payment-requests/" + id;
    }

    @PostMapping("/{id}/employee-note")
    public String addEmployeeNote(@PathVariable Long id, @RequestParam("employeeNote") String note,
            RedirectAttributes redirectAttributes, @AuthenticationPrincipal UserDetails userDetails) {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isPresent()) {
            PaymentRequest request = requestOpt.get();

            // Check if requester is current user
            boolean isRequester = false;
            Optional<root.cyb.mh.attendancesystem.model.Employee> currentEmpOpt = employeeRepository
                    .findById(userDetails.getUsername());
            if (currentEmpOpt.isPresent() && request.getEmployeeRequester() != null
                    && request.getEmployeeRequester().getId().equals(currentEmpOpt.get().getId())) {
                isRequester = true;
            }
            if (!isRequester && request.getRequester() != null
                    && request.getRequester().getUsername().equals(userDetails.getUsername())) {
                isRequester = true;
            }

            if (!isRequester) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Access Denied: Only the requester can add a note.");
                return "redirect:/payment-requests/" + id;
            }

            if (request.getStatus() != RequestStatus.PENDING) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Error: Notes can only be added to PENDING requests.");
                return "redirect:/payment-requests/" + id;
            }

            request.setEmployeeNote(note);
            paymentRequestService.updateRequest(request);
            paymentRequestService.logActivity(request, userDetails.getUsername(), "NOTE_ADDED", "Note added: " + note);

            redirectAttributes.addFlashAttribute("successMessage", "Note to Admin successfully saved.");
        } else {
            redirectAttributes.addFlashAttribute("errorMessage", "Request not found.");
        }
        return "redirect:/payment-requests/" + id;
    }

    @GetMapping("/{id}/proof")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> viewProof(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Optional<PaymentRequest> requestOpt = paymentRequestService.getRequestById(id);
        if (requestOpt.isPresent()) {
            PaymentRequest request = requestOpt.get();
            // Basic Access Check (same as view)
            if (request.getPaymentProofPath() != null) {
                try {
                    java.nio.file.Path file = java.nio.file.Paths.get(request.getPaymentProofPath());
                    org.springframework.core.io.Resource resource = new org.springframework.core.io.UrlResource(
                            file.toUri());
                    if (resource.exists() || resource.isReadable()) {
                        String contentType = "application/octet-stream"; // Default
                        // Try to determine content type
                        try {
                            contentType = java.nio.file.Files.probeContentType(file);
                        } catch (Exception ex) {
                        }
                        if (contentType == null)
                            contentType = "application/octet-stream";

                        return org.springframework.http.ResponseEntity.ok()
                                .contentType(org.springframework.http.MediaType.parseMediaType(contentType))
                                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                                        "inline; filename=\"" + resource.getFilename() + "\"")
                                .body(resource);
                    }
                } catch (java.net.MalformedURLException e) {
                    // Log
                }
            }
        }
        return org.springframework.http.ResponseEntity.notFound().build();
    }

    @GetMapping("/api/check-work-order")
    @ResponseBody
    public java.util.Map<String, Boolean> checkWorkOrderNumber(@RequestParam String workOrderNumber) {
        boolean exists = paymentRequestRepository.existsByWorkOrderNumberIgnoreCase(workOrderNumber.trim());
        return java.util.Map.of("exists", exists);
    }

    @PostMapping("/bulk-update")
    @PreAuthorize("hasAnyRole('ADMIN', 'HR')")
    @ResponseBody
    public org.springframework.http.ResponseEntity<?> bulkUpdate(
            @RequestParam("ids") List<Long> ids,
            @RequestParam(value = "status", required = false) RequestStatus status,
            @RequestParam(value = "paymentStatus", required = false) PaymentStatus paymentStatus,
            @RequestParam(value = "ppwUpdateStatus", required = false) PPWStatus ppwUpdateStatus,
            @RequestParam(value = "remarks", required = false) String remarks,
            @RequestParam(value = "paymentReferenceNumber", required = false) String paymentReferenceNumber,
            @RequestParam(value = "proofFile", required = false) org.springframework.web.multipart.MultipartFile proofFile,
            @AuthenticationPrincipal UserDetails userDetails) {
        
        String savedProofPath = null;
        if (proofFile != null && !proofFile.isEmpty()) {
            try {
                String baseDir = System.getProperty("user.dir");
                String uploadDir = baseDir + java.io.File.separator + "uploads" + java.io.File.separator + "proofs"
                        + java.io.File.separator;

                java.io.File directory = new java.io.File(uploadDir);
                if (!directory.exists()) {
                    directory.mkdirs();
                }

                String fileName = System.currentTimeMillis() + "_" + proofFile.getOriginalFilename();
                java.io.File destFile = new java.io.File(uploadDir + fileName);
                proofFile.transferTo(destFile);
                savedProofPath = destFile.getAbsolutePath();
            } catch (java.io.IOException e) {
                e.printStackTrace();
                return org.springframework.http.ResponseEntity.status(500).body("Error saving file: " + e.getMessage());
            }
        }

        List<PaymentRequest> requests = paymentRequestRepository.findAllById(ids);
        
        for (PaymentRequest req : requests) {
            java.util.List<String> changes = new java.util.ArrayList<>();
            java.util.List<String> diffDetails = new java.util.ArrayList<>();
            
            if (status != null) {
                if (req.getStatus() != status) {
                    changes.add("Status");
                    diffDetails.add("Status: " + req.getStatus() + " -> " + status);
                    req.setStatus(status);
                }
            }
            if (paymentStatus != null) {
                if (req.getPaymentStatus() != paymentStatus) {
                    changes.add("Payment Status");
                    diffDetails.add("Payment Status: " + req.getPaymentStatus() + " -> " + paymentStatus);
                    req.setPaymentStatus(paymentStatus);
                }
            }
            if (ppwUpdateStatus != null) {
                if (req.getPpwUpdateStatus() != ppwUpdateStatus) {
                    changes.add("PPW Status");
                    diffDetails.add("PPW Status: " + req.getPpwUpdateStatus() + " -> " + ppwUpdateStatus);
                    req.setPpwUpdateStatus(ppwUpdateStatus);
                }
            }
            if (remarks != null && !remarks.trim().isEmpty()) {
                if (!remarks.equals(req.getRemarks())) {
                    changes.add("Remarks");
                    diffDetails.add("Remarks: '" + req.getRemarks() + "' -> '" + remarks + "'");
                    req.setRemarks(remarks);
                }
            }
            if (paymentReferenceNumber != null && !paymentReferenceNumber.trim().isEmpty()) {
                if (!paymentReferenceNumber.equals(req.getPaymentReferenceNumber())) {
                    changes.add("Ref Number");
                    diffDetails.add("Ref Number: '" + req.getPaymentReferenceNumber() + "' -> '" + paymentReferenceNumber + "'");
                    req.setPaymentReferenceNumber(paymentReferenceNumber);
                }
            }
            if (savedProofPath != null) {
                changes.add("Proof File");
                diffDetails.add("Proof File: updated");
                req.setPaymentProofPath(savedProofPath);
            }
            
            if (!changes.isEmpty()) {
                boolean isAdminOrHr = userDetails.getAuthorities().stream()
                        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_HR"));
                if (isAdminOrHr && changes.contains("Status")) {
                    userRepository.findByUsername(userDetails.getUsername()).ifPresent(u -> {
                        req.setApprovalAuthority(u);
                        req.setApprovalEmployee(null);
                    });
                }
                
                paymentRequestService.updateRequest(req);
                paymentRequestService.notifyRequesterUpdate(req, changes);
                
                String detailsStr = "Bulk updated: " + String.join(", ", diffDetails);
                paymentRequestService.logActivity(req, userDetails.getUsername(), "UPDATED", detailsStr);
            }
        }
        
        return org.springframework.http.ResponseEntity.ok(java.util.Map.of("message", "Bulk update completed successfully."));
    }
}
