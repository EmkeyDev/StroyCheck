package kg.newbuild.newbuild_check.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Entity
@Table(name = "news_articles")
@Getter
@Setter
public class NewsArticle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "source_id")
    private NewsSource source;

    @Column(name = "external_url", columnDefinition = "text")
    private String externalUrl;

    @Column(name = "content_hash", columnDefinition = "text", nullable = false, unique = true)
    private String contentHash;

    @Column(columnDefinition = "text")
    private String title;

    @Column(name = "raw_text", columnDefinition = "text", nullable = false)
    private String rawText;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "fetched_at", nullable = false)
    private OffsetDateTime fetchedAt = OffsetDateTime.now();

    @Column(name = "processing_status", columnDefinition = "text", nullable = false)
    private String processingStatus = "NEW";

    @Column(name = "processing_error", columnDefinition = "text")
    private String processingError;
}