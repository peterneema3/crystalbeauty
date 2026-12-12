package ie.crystalbeauty.crystalbeauty.config;

import ie.crystalbeauty.crystalbeauty.account.AdminAccountService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import static org.mockito.Mockito.*;

class AdminBootstrapConfigTest {
    private final AdminAccountService accounts = mock(AdminAccountService.class);
    private final AdminBootstrapConfig config = new AdminBootstrapConfig();

    @Test void noBootstrapPasswordLeavesApplicationUsableWithoutCreatingAnAdmin() throws Exception {
        config.initialiseAdministrator(accounts, "admin@crystalbeauty.test", "")
                .run(new DefaultApplicationArguments());
        verify(accounts, never()).createInitialAdministrator(anyString(), anyString());
    }

    @Test void anExistingAdministratorIsNeverReset() throws Exception {
        when(accounts.hasAdministrator()).thenReturn(true);
        config.initialiseAdministrator(accounts, "admin@crystalbeauty.test", "A-test-password!2026")
                .run(new DefaultApplicationArguments());
        verify(accounts, never()).createInitialAdministrator(anyString(), anyString());
    }

    @Test void aSuppliedPasswordCreatesTheFirstAdministratorThroughTheService() throws Exception {
        config.initialiseAdministrator(accounts, "admin@crystalbeauty.test", "A-test-password!2026")
                .run(new DefaultApplicationArguments());
        verify(accounts).createInitialAdministrator("admin@crystalbeauty.test", "A-test-password!2026");
    }
}