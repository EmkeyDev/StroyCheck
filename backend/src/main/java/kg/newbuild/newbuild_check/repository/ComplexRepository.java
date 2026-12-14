package kg.newbuild.newbuild_check.repository;

import kg.newbuild.newbuild_check.entity.Complex;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ComplexRepository extends JpaRepository<Complex, Long> {

    @Query(value = """
        SELECT * FROM complexes
        WHERE similarity(name, :q) > 0.2
        ORDER BY similarity(name, :q) DESC
        LIMIT 5
        """, nativeQuery = true)
    List<Complex> search(@Param("q") String q);
}