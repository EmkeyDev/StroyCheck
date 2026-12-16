package kg.newbuild.newbuild_check.repository;

import kg.newbuild.newbuild_check.entity.NewsArticle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NewsArticleRepository extends JpaRepository<NewsArticle, Long> {
    boolean existsByContentHash(String contentHash);
    List<NewsArticle> findAllByProcessingStatusOrderByFetchedAtAsc(String processingStatus);
}