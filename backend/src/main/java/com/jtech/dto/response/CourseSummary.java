package com.jtech.dto.response;

public record CourseSummary(
    Long id,
    String code,
    String name,
    String description,
    String thumbnailUrl,
    long chapterCount, com.jtech.entity.Course.JlptLevel jlptLevel
) {}
