package kg.newbuild.newbuild_check.service;

import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.entity.ModerationItem;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import kg.newbuild.newbuild_check.repository.ModerationItemRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@Service
public class ModerationService {

    private final ModerationItemRepository moderationRepo;
    private final ComplexRepository complexRepo;
    private final ScoringService scoringService;

    public ModerationService(
            ModerationItemRepository moderationRepo,
            ComplexRepository complexRepo,
            ScoringService scoringService) {
        this.moderationRepo = moderationRepo;
        this.complexRepo = complexRepo;
        this.scoringService = scoringService;
    }

    public List<ModerationItem> listPending() {
        return moderationRepo.findAllByStatusOrderByCreatedAtDesc("PENDING");
    }

    public List<ModerationItem> listAll() {
        return moderationRepo.findAll();
    }

    @Transactional
    public Map<String, Object> approve(Long itemId, Long overrideComplexId, String moderatorNote) {
        ModerationItem item = moderationRepo.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Элемент модерации не найден"));

        if (!"PENDING".equals(item.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Элемент уже обработан: " + item.getStatus());
        }

        Complex targetComplex = item.getComplex();
        if (overrideComplexId != null) {
            targetComplex = complexRepo.findById(overrideComplexId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Указанный ЖК не найден"));
            item.setComplex(targetComplex);
        }

        if (targetComplex == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Не привязан ЖК — передай complexId при одобрении или создай объект заранее"
            );
        }

        String facts = item.getExtractedFacts();
        if (facts != null && !facts.isBlank()) {
            String existingFacts = targetComplex.getRawFacts();
            if (existingFacts == null || existingFacts.isBlank()) {
                targetComplex.setRawFacts(facts.trim());
            } else if (!existingFacts.contains(facts.trim())) {
                targetComplex.setRawFacts(existingFacts.trim() + " " + facts.trim());
            }
        }

        if (item.getReasonSource() != null && !item.getReasonSource().isBlank()) {
            targetComplex.setSource(item.getReasonSource().trim());
        }

        if (item.getReasonWeight() > 0 && item.getReasonText() != null && !item.getReasonText().isBlank()) {
            String newIssue = item.getReasonText().trim();
            String oldIssue = targetComplex.getIssueText();
            if (oldIssue == null || oldIssue.isBlank()) {
                targetComplex.setIssueText(newIssue);
            } else if (!oldIssue.contains(newIssue)) {
                targetComplex.setIssueText(oldIssue.trim() + "; " + newIssue);
            }
            targetComplex.setIssueWeight(Math.max(targetComplex.getIssueWeight(), item.getReasonWeight()));
        }

        if (Boolean.TRUE.equals(item.getSuggestedInBlacklist())) {
            targetComplex.setInBlacklist(true);
            targetComplex.setStatus("в списке незаконных");
        }
        if (item.getSuggestedPermitStatus() != null && !item.getSuggestedPermitStatus().isBlank()) {
            targetComplex.setPermitStatus(item.getSuggestedPermitStatus().trim());
        }
        if (item.getSuggestedGeoViolation() != null && !item.getSuggestedGeoViolation().isBlank()) {
            targetComplex.setGeoViolation(item.getSuggestedGeoViolation().trim());
        }

        // Сбрасываем старое AI-резюме, чтобы отчёт пересобрал пояснение по свежим фактам
        targetComplex.setAiSummary(null);
        Complex savedComplex = complexRepo.save(targetComplex);

        Report updatedReport = scoringService.calculate(savedComplex);

        item.setStatus("APPROVED");
        item.setModeratorNote(moderatorNote);
        item.setReviewedAt(OffsetDateTime.now());
        moderationRepo.save(item);

        return Map.of(
                "itemId", item.getId(),
                "status", item.getStatus(),
                "complexId", savedComplex.getId(),
                "score", updatedReport.score(),
                "level", updatedReport.level()
        );
    }

    @Transactional
    public Map<String, Object> reject(Long itemId, String moderatorNote) {
        ModerationItem item = moderationRepo.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Элемент модерации не найден"));

        if (!"PENDING".equals(item.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Элемент уже обработан: " + item.getStatus());
        }

        item.setStatus("REJECTED");
        item.setModeratorNote(moderatorNote);
        item.setReviewedAt(OffsetDateTime.now());
        moderationRepo.save(item);

        return Map.of(
                "itemId", item.getId(),
                "status", item.getStatus()
        );
    }
}