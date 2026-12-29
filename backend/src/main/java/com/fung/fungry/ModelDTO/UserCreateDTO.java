package com.fung.fungry.ModelDTO;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.Locale;

@Getter
@Setter
@ToString(exclude = "password")
@NoArgsConstructor
public class UserCreateDTO {
    @NotBlank(message = "UserName cannot be null")
    private String userName;
    @NotBlank(message = "UserEmail cannot be null")
    @Email(message = "Invalid email format")
    private String userEmail;
    @NotBlank(message = "Password cannot be blank")
    @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
    private String password;
    @NotBlank(message = "Phone number cannot be blank")
    private String phoneNumber;

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail == null ? null : userEmail.trim().toLowerCase(Locale.ROOT);
    }
}
