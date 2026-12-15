package kg.newbuild.newbuild_check.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "complexes")
@Getter
@Setter
public class Complex {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "developer_id")
    private Developer developer;

    private String address;
    private Double lat;
    private Double lon;

    @Column(name = "in_blacklist")
    private boolean inBlacklist;

    @Column(name = "permit_status")
    private String permitStatus;

    @Column(name = "geo_violation")
    private String geoViolation;

    @Column(name = "raw_facts", columnDefinition = "text")
    private String rawFacts;

    private String source;
    private String status;

    @Column(name = "issue_text")
    private String issueText;

    @Column(name = "issue_weight")
    private int issueWeight;

    @Column(name = "ai_summary", columnDefinition = "text")
    private String aiSummary;
}
