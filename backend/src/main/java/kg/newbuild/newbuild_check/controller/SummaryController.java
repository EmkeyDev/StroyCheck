package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import kg.newbuild.newbuild_check.service.GeminiService;
import kg.newbuild.newbuild_check.service.ScoringService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Slf4j
@RestController
@RequestMapping("/api/summary")
public class SummaryController {

    private final ComplexRepository repo;
    private final ScoringService scoring;
    private final GeminiService gemini;

    public SummaryController(ComplexRepository repo, ScoringService scoring, GeminiService gemini) {
        this.repo = repo;
        this.scoring = scoring;
        this.gemini = gemini;
    }

    public String generateAndCache(Complex c) {
        Report r = scoring.calculate(c);
        String text = gemini.summarize(c, r);
        if (!gemini.isFallback(text)) {
            c.setAiSummary(text);
            repo.save(c);
        }
        return text;
    }

    @PostMapping("/{id}")
    public Map<String, String> one(@PathVariable Long id) {
        Complex c = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ЖК не найден"));
        return Map.of("summary", generateAndCache(c));
    }

    @PostMapping("/generate-all")
    public String all() {
        CompletableFuture.runAsync(() -> {
            for (Complex c : repo.findAll()) {
                if (c.getAiSummary() != null) continue;
                try {
                    generateAndCache(c);
                    log.info("Резюме готово: id={}", c.getId());
                } catch (Exception e) {
                    log.warn("Ошибка для id={}: {}", c.getId(), e.getMessage());
                    if (String.valueOf(e.getMessage()).contains("429")) {
                        log.warn("Лимит исчерпан, останавливаюсь. Запустите позже ещё раз.");
                        return;
                    }
                }
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
            log.info("Генерация завершена");
        });
        return "Запущено, прогресс смотрите в логе бэкенда";
    }

    @PostMapping("/{id}/clear")
    public Map<String, Object> clearOne(@PathVariable Long id) {
        Complex c = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ЖК не найден"));
        c.setAiSummary(null);
        repo.save(c);
        return Map.of("id", c.getId(), "cleared", true);
    }

    @PostMapping("/clear-all")
    public Map<String, Object> clearAll() {
        List<Complex> all = repo.findAll();
        for (Complex c : all) {
            c.setAiSummary(null);
        }
        repo.saveAll(all);
        return Map.of("clearedCount", all.size());
    }
}