package com.jtech.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record SpeakingScenarioAdminResponse(
  long id,
  long chapterId,
  String title,
  String situation,
  String aiRole,
  String studentRole,
  List<SpeakingResponses.ScriptLine> script,
  int displayOrder,
  String status,
  int sessionCount,
  LocalDateTime createdAt,
  LocalDateTime updatedAt
) {}
