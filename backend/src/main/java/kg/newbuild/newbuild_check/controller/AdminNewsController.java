package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.entity.NewsSource;
import kg.newbuild.newbuild_check.repository.NewsSourceRepository;
import kg.newbuild.newbuild_check.service.NewsIngestionService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/admin/news")
public class AdminNewsController {

    private static final Set<String> TYPES = Set.of("RSS", "WEB", "MANUAL");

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

    /** Вернуть в очередь все статьи со статусом FAILED (например, после исправления ключа или модели). */
    @PostMapping("/retry-failed")
    public Map<String, Object> retryFailed() {
        return Map.of("requeued", ingestionService.requeueAllFailed());
    }

    @DeleteMapping("/sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSource(@PathVariable Long id) {
        if (!sourceRepo.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Источник не найден");
        }
        sourceRepo.deleteById(id);
    }

    @PatchMapping("/sources/{id}/toggle")
    public NewsSource toggleSource(@PathVariable Long id) {
        NewsSource source = sourceRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Источник не найден"));
        source.setActive(!Boolean.TRUE.equals(source.getActive()));
        return sourceRepo.save(source);
    }

    @GetMapping("/sources")
    public List<NewsSource> listSources() {
        return sourceRepo.findAll();
    }

    @PostMapping("/sources")
    public NewsSource addSource(@RequestBody NewsSource source) {
        String name = source.getName() == null ? "" : source.getName().trim();
        String url = source.getUrl() == null ? "" : source.getUrl().trim();
        String type = source.getSourceType() == null ? "RSS" : source.getSourceType().trim().toUpperCase(Locale.ROOT);

        if (name.isEmpty() || url.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите название и ссылку");
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ссылка должна начинаться с http:// или https://");
        }
        if (!TYPES.contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Тип источника: RSS, WEB или MANUAL");
        }

        source.setId(null);
        source.setName(name);
        source.setUrl(url);
        source.setSourceType(type);

        try {
            return sourceRepo.save(source);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Источник с такой ссылкой уже добавлен");
        }
    }
}
