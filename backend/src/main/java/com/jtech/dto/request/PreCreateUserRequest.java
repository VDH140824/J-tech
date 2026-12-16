package com.jtech.dto.request;

import jakarta.validation.constraints.NotBlank;
import java.util.Locale;

public class PreCreateUserRequest {

    @NotBlank(message = "Email không được để trống")
    private String email;

    @NotBlank(message = "Role không được để trống")
    private String role;

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }
}
