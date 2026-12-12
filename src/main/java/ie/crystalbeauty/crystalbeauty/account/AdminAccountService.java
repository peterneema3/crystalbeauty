package ie.crystalbeauty.crystalbeauty.account;

import jakarta.validation.Validator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
public class AdminAccountService {
    private final CustomerAccountRepository accounts;
    private final PasswordEncoder passwords;
    private final Validator validator;

    public AdminAccountService(CustomerAccountRepository accounts,
                               PasswordEncoder passwords, Validator validator) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.validator = validator;
    }

    @Transactional(readOnly = true)
    public Page<CustomerAccount> list(int page) {
        return accounts.findAll(PageRequest.of(Math.max(0, page), 20, Sort.by("id")));
    }

    @Transactional
    public void createStaff(RegistrationForm form) {
        validate(form);
        create(form, AccountRole.STAFF);
    }

    @Transactional
    public void setEnabled(Long id, boolean enabled) {
        CustomerAccount account = accounts.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        // Administrator accounts cannot be disabled through this classroom screen.
        if (account.getRole() == AccountRole.ADMIN) {
            throw new IllegalArgumentException("Administrator accounts cannot be disabled from this page.");
        }
        account.setEnabled(enabled);
    }

    @Transactional(readOnly = true)
    public boolean hasAdministrator() {
        return accounts.existsByRole(AccountRole.ADMIN);
    }

    @Transactional
    public void createInitialAdministrator(String email, String password) {
        // A disabled administrator still counts. Never reset or promote an existing account.
        if (accounts.existsByRole(AccountRole.ADMIN)) return;
        RegistrationForm form = new RegistrationForm();
        form.setName("Administrator");
        form.setEmail(email);
        form.setPassword(password);
        form.setConfirmPassword(password);
        validate(form);
        create(form, AccountRole.ADMIN);
    }

    private void validate(RegistrationForm form) {
        if (!validator.validate(form).isEmpty()
                || !form.getPassword().equals(form.getConfirmPassword())) {
            throw new IllegalArgumentException("Enter a valid name and email, and matching passwords of 12 to 128 characters.");
        }
    }

    private void create(RegistrationForm form, AccountRole role) {
        String email = form.getEmail().trim().toLowerCase(Locale.ROOT);
        if (accounts.findByEmail(email).isPresent()) {
            throw new IllegalArgumentException("An account already uses this email. Use a different email address.");
        }
        accounts.saveAndFlush(new CustomerAccount(form.getName().trim(), email,
                passwords.encode(form.getPassword()), role));
    }
}