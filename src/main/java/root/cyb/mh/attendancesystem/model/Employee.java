package root.cyb.mh.attendancesystem.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@lombok.EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Employee {

    @Id
    @lombok.EqualsAndHashCode.Include
    private String id; // Corresponds to ZK User ID

    private String name;
    private String cardId;
    private String role;

    @jakarta.persistence.ManyToOne
    @JsonIgnoreProperties({"reportsTo", "reportsToAssistant", "department", "password", "photoBase64"})
    private Department department;

    @jakarta.persistence.ManyToOne
    @JsonIgnoreProperties({"reportsTo", "reportsToAssistant", "department", "password", "photoBase64"})
    private Employee reportsTo; // The supervisor this employee reports to

    @jakarta.persistence.ManyToOne
    @JsonIgnoreProperties({"reportsTo", "reportsToAssistant", "department", "password", "photoBase64"})
    private Employee reportsToAssistant; // The backup/assistant supervisor

    private String designation; // e.g. Manager, MD, Senior Developer

    private String email;

    // This field acts as the "Password" for Employee Login
    private String username;

    // Legacy password field, can be ignored or removed later
    private String password;
    @jakarta.persistence.Column(length = 100000) // Large text for Base64 image
    private String photoBase64;

    private Integer annualLeaveQuota; // Null means use global default
    private Integer sickLeaveQuota; // Null means use global default
    private Integer casualLeaveQuota; // Null means use global default

    @jakarta.persistence.Column(columnDefinition = "boolean default false")
    private boolean isGuest = false;

    @jakarta.persistence.Column(columnDefinition = "boolean default false")
    private boolean isAnalyst = false;

    @jakarta.persistence.Column(columnDefinition = "boolean default false")
    private boolean isAnalystController = false;

    @jakarta.persistence.Column(columnDefinition = "boolean default false")
    private boolean canViewAllPaymentRequests = false;

    @jakarta.persistence.Column(columnDefinition = "boolean default false")
    private boolean canAccessWorkOrders = false;

    private java.time.LocalDate joiningDate;
    private java.time.LocalDate dateOfBirth;

    private String avatarPath;

    private String coverPhotoPath;

    private Integer coverPhotoPosY; // 0 (top) to 100 (bottom), defaults to 50 (center)

    @jakarta.persistence.Column(columnDefinition = "boolean default false")
    private boolean extensionForceLogout = false;

    // Payroll
    private Double monthlySalary;
    private Double fixedAllowance; // Recurring every month

    // Bank Details
    private String bankName;
    private String accountNumber;

    public int getEffectiveSickQuota(int globalDefaultSick) {
        if (sickLeaveQuota != null) {
            return sickLeaveQuota;
        }
        return globalDefaultSick;
    }

    public int getEffectiveCasualQuota(int globalDefaultCasual) {
        if (casualLeaveQuota != null) {
            return casualLeaveQuota;
        }
        if (annualLeaveQuota != null) {
            return annualLeaveQuota;
        }
        return globalDefaultCasual;
    }

    public int getEffectiveQuota(int globalDefault) {
        int defaultSick = globalDefault / 2;
        int defaultCasual = Math.max(0, globalDefault - defaultSick);
        return getEffectiveSickQuota(defaultSick) + getEffectiveCasualQuota(defaultCasual);
    }

    public boolean isCanAccessWorkOrders() {
        return canAccessWorkOrders;
    }

    public boolean getCanAccessWorkOrders() {
        return canAccessWorkOrders;
    }

    public boolean isCanViewAllPaymentRequests() {
        return canViewAllPaymentRequests;
    }

    public boolean getCanViewAllPaymentRequests() {
        return canViewAllPaymentRequests;
    }
}
