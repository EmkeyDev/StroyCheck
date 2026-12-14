package kg.newbuild.newbuild_check.dto;

import java.util.List;

public record Report(
        Long complexId,
        String name,
        String developer,
        int score,
        String level,
        List<Reason> reasons
) {}