package kg.newbuild.newbuild_check.dto;

import java.math.BigDecimal;

public record ParsedNewsDraft(
        boolean relevantToConstruction,
        String complexName,
        String address,
        String extractedFacts,
        String reasonText,
        int reasonWeight,
        String managerQuestion,
        Boolean suggestedInBlacklist,
        String suggestedPermitStatus,
        String suggestedGeoViolation,
        BigDecimal confidence
) {}