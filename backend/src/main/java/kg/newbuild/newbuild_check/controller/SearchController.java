package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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