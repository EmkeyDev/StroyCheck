package kg.newbuild.newbuild_check.controller;

import kg.newbuild.newbuild_check.entity.ModerationItem;
import kg.newbuild.newbuild_check.service.ModerationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/moderation")
public class AdminModerationController {

    private final ModerationService moderationService;

    public AdminModerationController(ModerationService moderationService) {
        this.moderationService = moderationService;
    }

    @GetMapping("/pending")
    public List<ModerationItem> pending() {
        return moderationService.listPending();
    }

    @GetMapping
    public List<ModerationItem> all() {
        return moderationService.listAll();
    }

    @PostMapping("/{id}/approve")
    public Map<String, Object> approve(
            @PathVariable Long id,
            @RequestParam(required = false) Long complexId,
            @RequestBody(required = false) Map<String, Object> body) {
        String note = body != null && body.get("note") != null ? body.get("note").toString() : null;
        return moderationService.approve(id, complexId, note);
    }

    @PostMapping("/{id}/reject")
    public Map<String, Object> reject(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        String note = body != null && body.get("note") != null ? body.get("note").toString() : null;
        return moderationService.reject(id, note);
    }
}