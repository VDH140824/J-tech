package com.jtech.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SpeakingScenarioRequest(
  @NotBlank(message = "Tiêu đề không được để trống")
  @Size(max = 200, message = "Tiêu đề không được vượt quá 200 ký tự")
  String title,
  @NotBlank(message = "Tình huống không được để trống") String situation,
  @NotBlank(message = "Vai AI không được để trống")
  @Size(max = 100, message = "Vai AI không được vượt quá 100 ký tự")
  String aiRole,
  @NotBlank(message = "Vai học viên không được để trống")
  @Size(max = 100, message = "Vai học viên không được vượt quá 100 ký tự")
  String studentRole,
  @NotEmpty(message = "Kịch bản cần có ít nhất một lượt thoại")
  List<@NotNull @Valid ScriptLineRequest> script,
  Integer displayOrder,
  @NotBlank(message = "Trạng thái không được để trống")
  @Pattern(
    regexp = "DRAFT|PUBLISHED|HIDDEN|ARCHIVED",
    message = "Trạng thái không hợp lệ"
  )
  String status
) {
  public record ScriptLineRequest(
    @NotBlank(message = "Người nói không được để trống") String speaker,
    @NotEmpty(message = "Mỗi lượt thoại cần có ít nhất một đoạn")
    List<@NotNull @Valid ScriptSegmentRequest> segments,
    @NotBlank(message = "Bản dịch không được để trống") String translation,
    String hint
  ) {}

  public record ScriptSegmentRequest(
    @NotBlank(message = "Nội dung đoạn thoại không được để trống") String text,
    Boolean free
  ) {}
}
