package kg.newbuild.newbuild_check.repository;

import kg.newbuild.newbuild_check.entity.NewsSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NewsSourceRepository extends JpaRepository<NewsSource, Long> {
    List<NewsSource> findAllByActiveTrueOrderByIdAsc();
}