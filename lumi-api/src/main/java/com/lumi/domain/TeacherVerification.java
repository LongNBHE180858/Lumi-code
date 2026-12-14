package com.lumi.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;

/**
 * Lưu hồ sơ xác minh giáo viên và kết quả xét duyệt.
 */
@Entity
@Table(name = "teacher_verifications")
@SuppressWarnings("common-java:DuplicatedBlocks")
public class TeacherVerification implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "sequenceGenerator")
    @SequenceGenerator(name = "sequenceGenerator")
    @Column(name = "id")
    private Long id;

    @Size(max = 1000)
    @Column(name = "identity_document_url", length = 1000)
    private String identityDocumentUrl;

    @JsonIgnore
    @Column(name = "national_id_encrypted", columnDefinition = "text")
    private String nationalIdEncrypted;

    @JsonIgnore
    @Size(max = 64)
    @Column(name = "national_id_hash", length = 64, unique = true)
    private String nationalIdHash;

    @JsonIgnore
    @Column(name = "tax_id_encrypted", columnDefinition = "text")
    private String taxIdEncrypted;

    @Size(max = 50)
    @Column(name = "bank_code", length = 50)
    private String bankCode;

    @Size(max = 255)
    @Column(name = "bank_name", length = 255)
    private String bankName;

    @JsonIgnore
    @Column(name = "bank_account_encrypted", columnDefinition = "text")
    private String bankAccountEncrypted;

    @Size(max = 255)
    @Column(name = "account_holder_name", length = 255)
    private String accountHolderName;

    @Column(name = "consent_accepted_at")
    private Instant consentAcceptedAt;

    @JsonIgnore
    @Size(max = 64)
    @Column(name = "consent_ip_address", length = 64)
    private String consentIpAddress;

    @Size(max = 50)
    @Column(name = "consent_policy_version", length = 50)
    private String consentPolicyVersion;

    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;

    @Size(max = 20)
    @Column(name = "verification_status", length = 20)
    private String verificationStatus;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @ManyToOne(optional = false)
    @NotNull
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    private User reviewedBy;

    // jhipster-needle-entity-add-field - JHipster will add fields here

    public Long getId() {
        return this.id;
    }

    public TeacherVerification id(Long id) {
        this.setId(id);
        return this;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getIdentityDocumentUrl() {
        return this.identityDocumentUrl;
    }

    public TeacherVerification identityDocumentUrl(String identityDocumentUrl) {
        this.setIdentityDocumentUrl(identityDocumentUrl);
        return this;
    }

    public void setIdentityDocumentUrl(String identityDocumentUrl) {
        this.identityDocumentUrl = identityDocumentUrl;
    }

    public String getVerificationStatus() {
        return this.verificationStatus;
    }

    public TeacherVerification verificationStatus(String verificationStatus) {
        this.setVerificationStatus(verificationStatus);
        return this;
    }

    public void setVerificationStatus(String verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public String getNotes() {
        return this.notes;
    }

    public TeacherVerification notes(String notes) {
        this.setNotes(notes);
        return this;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public Instant getSubmittedAt() {
        return this.submittedAt;
    }

    public TeacherVerification submittedAt(Instant submittedAt) {
        this.setSubmittedAt(submittedAt);
        return this;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Instant getApprovedAt() {
        return this.approvedAt;
    }

    public TeacherVerification approvedAt(Instant approvedAt) {
        this.setApprovedAt(approvedAt);
        return this;
    }

    public void setApprovedAt(Instant approvedAt) {
        this.approvedAt = approvedAt;
    }

    public Instant getReviewedAt() {
        return this.reviewedAt;
    }

    public TeacherVerification reviewedAt(Instant reviewedAt) {
        this.setReviewedAt(reviewedAt);
        return this;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public User getUser() {
        return this.user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public TeacherVerification user(User user) {
        this.setUser(user);
        return this;
    }

    public User getReviewedBy() {
        return this.reviewedBy;
    }

    public void setReviewedBy(User user) {
        this.reviewedBy = user;
    }

    public TeacherVerification reviewedBy(User user) {
        this.setReviewedBy(user);
        return this;
    }

    public String getNationalIdEncrypted() {
        return this.nationalIdEncrypted;
    }

    public void setNationalIdEncrypted(String nationalIdEncrypted) {
        this.nationalIdEncrypted = nationalIdEncrypted;
    }

    public String getNationalIdHash() {
        return this.nationalIdHash;
    }

    public void setNationalIdHash(String nationalIdHash) {
        this.nationalIdHash = nationalIdHash;
    }

    public String getTaxIdEncrypted() {
        return this.taxIdEncrypted;
    }

    public void setTaxIdEncrypted(String taxIdEncrypted) {
        this.taxIdEncrypted = taxIdEncrypted;
    }

    public String getBankCode() {
        return this.bankCode;
    }

    public void setBankCode(String bankCode) {
        this.bankCode = bankCode;
    }

    public String getBankName() {
        return this.bankName;
    }

    public void setBankName(String bankName) {
        this.bankName = bankName;
    }

    public String getBankAccountEncrypted() {
        return this.bankAccountEncrypted;
    }

    public void setBankAccountEncrypted(String bankAccountEncrypted) {
        this.bankAccountEncrypted = bankAccountEncrypted;
    }

    public String getAccountHolderName() {
        return this.accountHolderName;
    }

    public void setAccountHolderName(String accountHolderName) {
        this.accountHolderName = accountHolderName;
    }

    public Instant getConsentAcceptedAt() {
        return this.consentAcceptedAt;
    }

    public void setConsentAcceptedAt(Instant consentAcceptedAt) {
        this.consentAcceptedAt = consentAcceptedAt;
    }

    public String getConsentIpAddress() {
        return this.consentIpAddress;
    }

    public void setConsentIpAddress(String consentIpAddress) {
        this.consentIpAddress = consentIpAddress;
    }

    public String getConsentPolicyVersion() {
        return this.consentPolicyVersion;
    }

    public void setConsentPolicyVersion(String consentPolicyVersion) {
        this.consentPolicyVersion = consentPolicyVersion;
    }

    public String getRejectionReason() {
        return this.rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    // jhipster-needle-entity-add-getters-setters - JHipster will add getters and setters here

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TeacherVerification)) {
            return false;
        }
        return getId() != null && getId().equals(((TeacherVerification) o).getId());
    }

    @Override
    public int hashCode() {
        // see https://vladmihalcea.com/how-to-implement-equals-and-hashcode-using-the-jpa-entity-identifier/
        return getClass().hashCode();
    }

    // prettier-ignore
    @Override
    public String toString() {
        return "TeacherVerification{" +
            "id=" + getId() +
            ", identityDocumentUrl='" + getIdentityDocumentUrl() + "'" +
            ", verificationStatus='" + getVerificationStatus() + "'" +
            ", notes='" + getNotes() + "'" +
            ", submittedAt='" + getSubmittedAt() + "'" +
            ", approvedAt='" + getApprovedAt() + "'" +
            ", reviewedAt='" + getReviewedAt() + "'" +
            "}";
    }
}
