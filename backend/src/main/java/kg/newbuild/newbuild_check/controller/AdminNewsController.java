package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.entity.NewsSource;
import kg.newbuild.newbuild_check.repository.NewsSourceRepository;
import kg.newbuild.newbuild_check.service.NewsIngestionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/news")
public class AdminNewsController {

    private final NewsIngestionService ingestionService;
    private final NewsSourceRepository sourceRepo;

    public AdminNewsController(NewsIngestionService ingestionService, NewsSourceRepository sourceRepo) {
        this.ingestionService = ingestionService;
        this.sourceRepo = sourceRepo;
    }

    @PostMapping("/fetch")
    public Map<String, Object> fetchNow() {
        return ingestionService.runFetchAndParseCycle();
    }

    @GetMapping("/sources")
    public List<NewsSource> listSources() {
        return sourceRepo.findAll();
    }

    @PostMapping("/sources")
    public NewsSource addSource(@RequestBody NewsSource source) {
        source.setId(null);
        return sourceRepo.save(source);
    }
}