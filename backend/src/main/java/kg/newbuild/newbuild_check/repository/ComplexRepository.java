package kg.newbuild.newbuild_check.repository;

import kg.newbuild.newbuild_check.entity.Complex;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ComplexRepository extends JpaRepository<Complex, Long> {

    // Ищет по названию ЖК, застройщику и адресу (нечётко, с опечатками)
    @Query(value = """
        SELECT c.* FROM complexes c
        LEFT JOIN developers d ON d.id = c.developer_id
        WHERE c.name ILIKE '%' || :q || '%'
           OR d.name ILIKE '%' || :q || '%'
           OR c.address ILIKE '%' || :q || '%'
           OR GREATEST(word_similarity(:q, c.name),
                       word_similarity(:q, COALESCE(d.name, '')),
                       word_similarity(:q, COALESCE(c.address, ''))) > 0.45
        ORDER BY GREATEST(word_similarity(:q, c.name),
                          word_similarity(:q, COALESCE(d.name, '')),
                          word_similarity(:q, COALESCE(c.address, ''))) DESC
        LIMIT 8
        """, nativeQuery = true)
    List<Complex> search(@Param("q") String q);
}
