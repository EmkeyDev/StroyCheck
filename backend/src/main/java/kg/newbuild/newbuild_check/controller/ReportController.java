package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import kg.newbuild.newbuild_check.service.GeminiService;
import kg.newbuild.newbuild_check.service.ScoringService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class ReportController {

    private final ComplexRepository repo;
    private final ScoringService scoring;
    private final GeminiService gemini;

    public ReportController(ComplexRepository repo, ScoringService scoring, GeminiService gemini) {
        this.repo = repo;
        this.scoring = scoring;
        this.gemini = gemini;
    }

    private Report resolveReport(Complex c) {
        Report base = scoring.calculate(c);
        String cachedSummary = (c.getAiSummary() != null && !c.getAiSummary().isBlank())
                ? c.getAiSummary()
                : null;

        return new Report(
                base.complexId(),
                base.name(),
                base.developer(),
                base.address(),
                base.facts(),
                base.source(),
                base.score(),
                base.level(),
                base.reasons(),
                cachedSummary
        );
    }

    @GetMapping("/report")
    public Report report(@RequestParam String q) {
        Complex c = repo.search(q).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ЖК не найден"));
        return resolveReport(c);
    }

    @GetMapping("/report/{id}")
    public Report reportById(@PathVariable Long id) {
        Complex c = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ЖК не найден"));
        return resolveReport(c);
    }

    @PostMapping("/report/{id}/summary")
    public Map<String, String> generateForReport(@PathVariable Long id) {
        Complex c = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ЖК не найден"));
        Report r = scoring.calculate(c);
        String text = gemini.summarize(c, r);
        if (!gemini.isFallback(text)) {
            c.setAiSummary(text);
            repo.save(c);
        }
        return Map.of("summary", text);
    }
}