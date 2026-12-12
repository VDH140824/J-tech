package com.jtech.controller;

import com.jtech.dto.request.SpeakingScenarioRequest;
import com.jtech.dto.response.DeleteResultResponse;
import com.jtech.dto.response.SpeakingScenarioAdminResponse;
import com.jtech.service.ModeratorSpeakingScenarioService;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/moderator")
@PreAuthorize("hasAnyAuthority('ROLE_MODERATOR', 'MODERATOR')")
public class ModeratorSpeakingController {

  private final ModeratorSpeakingScenarioService scenarios;

  public ModeratorSpeakingController(
    ModeratorSpeakingScenarioService scenarios
  ) {
    this.scenarios = scenarios;
  }

  @GetMapping("/chapters/{chapterId}/speaking-scenarios")
  public List<SpeakingScenarioAdminResponse> list(
    @PathVariable long chapterId
  ) {
    return scenarios.list(chapterId);
  }

  @PostMapping("/chapters/{chapterId}/speaking-scenarios")
  @ResponseStatus(HttpStatus.CREATED)
  public SpeakingScenarioAdminResponse create(
    @PathVariable long chapterId,
    @Valid @RequestBody SpeakingScenarioRequest request,
    Principal principal
  ) {
    return scenarios.create(chapterId, request, principal.getName());
  }

  @PutMapping("/speaking-scenarios/{id}")
  public SpeakingScenarioAdminResponse update(
    @PathVariable long id,
    @Valid @RequestBody SpeakingScenarioRequest request,
    Principal principal
  ) {
    return scenarios.update(id, request, principal.getName());
  }

  @DeleteMapping("/speaking-scenarios/{id}")
  public DeleteResultResponse delete(
    @PathVariable long id,
    Principal principal
  ) {
    return scenarios.delete(id, principal.getName());
  }
}
