package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

private final ComplexRepository repo;
private final ScoringService scoring;

@RestController
@RequestMapping("/api")
public class SearchController {

    private final ComplexRepository repo;

    public SearchController(ComplexRepository repo) {
        this.repo = repo;
    }

    @GetMapping("/search")
    public List<Complex> search(@RequestParam String q) {
        return repo.search(q);
    }
}

public SearchController(ComplexRepository repo, ScoringService scoring) {
    this.repo = repo;
    this.scoring = scoring;
}

@GetMapping("/complexes")
public List<ComplexSummary> all() {
    return repo.findAll().stream().map(c -> {
        Report r = scoring.calculate(c);
        return new ComplexSummary(c.getId(), c.getName(), c.getAddress(),
                c.getStatus(), c.getLat(), c.getLon(), r.score(), r.level());
    }).toList();
}