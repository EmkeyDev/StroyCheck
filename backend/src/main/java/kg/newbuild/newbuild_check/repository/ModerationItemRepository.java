package kg.newbuild.newbuild_check.repository;

import kg.newbuild.newbuild_check.entity.ModerationItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ModerationItemRepository extends JpaRepository<ModerationItem, Long> {
    List<ModerationItem> findAllByStatusOrderByCreatedAtDesc(String status);
}