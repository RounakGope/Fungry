package com.fung.fungry.ModelDTO;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

import java.util.Locale;

@Data
@ToString(exclude = "password")
public class LoginRequestDTO {
    @NotBlank(message = "UserEmail cannot be blank")
    private String userEmail;
    @NotBlank(message = "Password cannot be blank")
    @Size(max = 72, message = "Password cannot exceed 72 characters")
    private String password;

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail == null ? null : userEmail.trim().toLowerCase(Locale.ROOT);
    }
}