package in.dishdash.audit;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.auth.AdminAccessResolver;
import in.dishdash.common.auth.RemoteAdminAccessResolver;
import in.dishdash.common.testing.ServiceTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The other tests replace sign-in with TestAuth. This one starts with the beans production uses. */
class RealWiringIT extends ServiceTest {
    @Autowired
    AdminAccessResolver admins;

    @Test
    void startsWithTheRealSecurityBeans() {
        assertThat(admins).isInstanceOf(RemoteAdminAccessResolver.class);
        api.get("/api/v1/admin/audit-logs").expect(401, "UNAUTHORIZED");
    }
}
