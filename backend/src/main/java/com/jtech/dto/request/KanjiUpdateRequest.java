package com.jtech.dto.request;

import com.jtech.entity.Kanji;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

public record KanjiUpdateRequest(
        @NotBlank @Size(max = 10) String characterText,
        @Size(max = 50) String sinoVietnamese,
        @Size(max = 100) @Pattern(regexp = "[\\p{IsHiragana}\\p{IsKatakana}ー]*", message = "Âm On chỉ chấp nhận Hiragana, Katakana và dấu kéo dài âm ー.") String onyomi,
        @Size(max = 100) @Pattern(regexp = "[\\p{IsHiragana}\\p{IsKatakana}ー]*", message = "Âm Kun chỉ chấp nhận Hiragana, Katakana và dấu kéo dài âm ー.") String kunyomi,
        @NotBlank @Size(max = 255) String meaningVi,
        @Size(max = 16000) String examples,
        @Size(max = 16000) String mnemonicStory,
        boolean removeImage,
        @NotNull @Min(0) Integer displayOrder,
        @NotNull Kanji.Status status
) {}
