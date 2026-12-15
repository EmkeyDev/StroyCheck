package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.dto.ComplexSummary;
import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import kg.newbuild.newbuild_check.service.ScoringService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class SearchController {

    private final ComplexRepository repo;
    private final ScoringService scoring;

    public SearchController(ComplexRepository repo, ScoringService scoring) {
        this.repo = repo;
        this.scoring = scoring;
    }

    @GetMapping("/search")
    public List<Complex> search(@RequestParam String q) {
        return repo.search(q);
    }

    @GetMapping("/complexes")
    public List<ComplexSummary> all() {
        return repo.findAll().stream().map(c -> {
            Report r = scoring.calculate(c);
            return new ComplexSummary(c.getId(), c.getName(), c.getAddress(),
                    c.getStatus(), c.getLat(), c.getLon(), r.score(), r.level());
        }).toList();
    }
}