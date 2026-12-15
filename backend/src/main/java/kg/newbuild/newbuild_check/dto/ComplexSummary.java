package kg.newbuild.newbuild_check.dto;

public record ComplexSummary(
        Long id,
        String name,
        String address,
        String status,
        Double lat,
        Double lon,
        int score,
        String level
) {}