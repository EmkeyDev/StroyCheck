package kg.newbuild.newbuild_check.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "moderation_items")
@Getter
@Setter
public class ModerationItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "article_id", nullable = false)
    private NewsArticle article;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "complex_id")
    private Complex complex;

    @Column(name = "proposed_complex_name", columnDefinition = "text")
    private String proposedComplexName;

    @Column(name = "proposed_address", columnDefinition = "text")
    private String proposedAddress;

    @Column(name = "extracted_facts", columnDefinition = "text", nullable = false)
    private String extractedFacts;

    @Column(name = "reason_text", columnDefinition = "text", nullable = false)
    private String reasonText;

    @Column(name = "reason_weight", nullable = false)
    private int reasonWeight = 0;

    @Column(name = "reason_source", columnDefinition = "text")
    private String reasonSource;

    @Column(name = "manager_question", columnDefinition = "text")
    private String managerQuestion;

    @Column(name = "suggested_in_blacklist")
    private Boolean suggestedInBlacklist;

    @Column(name = "suggested_permit_status", columnDefinition = "text")
    private String suggestedPermitStatus;

    @Column(name = "suggested_geo_violation", columnDefinition = "text")
    private String suggestedGeoViolation;

    @Column(name = "ai_confidence", precision = 4, scale = 3)
    private BigDecimal aiConfidence;

    @Column(columnDefinition = "text", nullable = false)
    private String status = "PENDING";

    @Column(name = "moderator_note", columnDefinition = "text")
    private String moderatorNote;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;
}