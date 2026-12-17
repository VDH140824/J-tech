package com.jtech.dto.request;
import com.jtech.entity.Course;
import jakarta.validation.constraints.*;
public record CourseRequest(
        @NotBlank(message = "Vui lòng nhập mã khóa học.") @Size(max = 20, message = "Mã khóa học tối đa 20 ký tự.")
        @Pattern(regexp = " *(?:\\p{L}\\p{M}*|[0-9])+ *", message = "Mã khóa học chỉ được chứa chữ và số, không có khoảng trắng hoặc ký tự đặc biệt.") String code,
        @NotBlank(message = "Vui lòng nhập tên khóa học.") @Size(max = 150, message = "Tên khóa học tối đa 150 ký tự.")
        @Pattern(regexp = "(?:\\p{L}\\p{M}*|[0-9]| )+", message = "Tên khóa học chỉ được chứa chữ, số và khoảng trắng, không có ký tự đặc biệt.") String name,
        @Size(max = 10000, message = "Mô tả tối đa 10.000 ký tự.") String description,
        @Size(max = 500, message = "Đường dẫn ảnh tối đa 500 ký tự.") String thumbnailUrl,
        @NotNull(message = "Vui lòng nhập thứ tự hiển thị.") @Min(value = 0, message = "Thứ tự hiển thị phải là số nguyên không âm.") Integer displayOrder,
        @NotNull(message = "Vui lòng chọn trạng thái.") Course.Status status, Course.JlptLevel jlptLevel) {}
