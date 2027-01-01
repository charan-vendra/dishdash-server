package in.dishdash.identity.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.customer.CustomerAdminService;
import in.dishdash.identity.customer.CustomerDtos.Customer;
import in.dishdash.identity.customer.CustomerDtos.Suspend;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/customers")
@RequiredArgsConstructor
public class CustomerAdminController {
    private final CustomerAdminService customers;

    @AdminOnly("customers.view")
    @GetMapping
    Page<Customer> list(@QueryParams ListQuery q) {
        return customers.list(q.userStatus(), q.search, q);
    }

    @AdminOnly("customers.view")
    @GetMapping("/{id}")
    Customer get(@PathVariable UUID id) {
        return customers.get(id);
    }

    @AdminOnly("customers.suspend")
    @PostMapping("/{id}/suspend")
    Customer suspend(
            AuthenticatedUser admin, @PathVariable UUID id, @Valid @RequestBody Suspend dto, RequestContext ctx) {
        return customers.suspend(admin.id(), id, dto.reason(), ctx);
    }

    @AdminOnly("customers.suspend")
    @PostMapping("/{id}/reactivate")
    Customer reactivate(AuthenticatedUser admin, @PathVariable UUID id, RequestContext ctx) {
        return customers.reactivate(admin.id(), id, ctx);
    }
}
