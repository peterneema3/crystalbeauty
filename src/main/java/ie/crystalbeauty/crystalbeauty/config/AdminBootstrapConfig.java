package ie.crystalbeauty.crystalbeauty.config;

import ie.crystalbeauty.crystalbeauty.account.AdminAccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AdminBootstrapConfig {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapConfig.class);

    @Bean
    public ApplicationRunner initialiseAdministrator(AdminAccountService accounts,
                                                     @Value("${app.bootstrap.admin-email:admin@crystalbeauty.test}") String email,
                                                     @Value("${app.bootstrap.admin-password:}") String password) {
        return args -> {
            if (accounts.hasAdministrator()) return;
            if (password.isBlank()) {
                log.info("No administrator exists. Set APP_BOOTSTRAP_ADMIN_PASSWORD to create the first administrator.");
                return;
            }
            accounts.createInitialAdministrator(email, password);
            log.info("Initial administrator created. Remove the bootstrap password from the run configuration.");
        };
    }
}