package stayhub.model;

/** Input of guest registration (Figure 10.11). */
public record RegistrationForm(String name, String email, String phone, String password) { }
