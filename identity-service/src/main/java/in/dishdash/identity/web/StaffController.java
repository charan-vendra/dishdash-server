package in.dishdash.identity.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.staff.StaffDtos.Invite;
import in.dishdash.identity.staff.StaffDtos.Invited;
import in.dishdash.identity.staff.StaffDtos.RoleView;
import in.dishdash.identity.staff.StaffDtos.SetRoles;
import in.dishdash.identity.staff.StaffDtos.StaffMember;
import in.dishdash.identity.staff.StaffService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class StaffController {
    private final StaffService staff;

    @AdminOnly("admin_staff.view")
    @GetMapping("/staff")
    Page<StaffMember> list(@QueryParams ListQuery q) {
        return staff.list(q.userStatus(), q.search, q);
    }

    @AdminOnly("admin_staff.view")
    @GetMapping("/roles")
    List<RoleView> roles() {
        return staff.listRoles();
    }

    @AdminOnly("admin_staff.view")
    @GetMapping("/staff/{id}")
    StaffMember get(@PathVariable UUID id) {
        return staff.get(id);
    }

    @AdminOnly("admin_staff.manage")
    @PostMapping("/staff")
    @ResponseStatus(HttpStatus.CREATED)
    Invited invite(AuthenticatedUser admin, @Valid @RequestBody Invite dto, RequestContext ctx) {
        return staff.invite(admin.id(), dto.email(), dto.name(), dto.roleKeys(), ctx);
    }

    @AdminOnly("admin_staff.manage")
    @PutMapping("/staff/{id}/roles")
    StaffMember setRoles(
            AuthenticatedUser admin, @PathVariable UUID id, @Valid @RequestBody SetRoles dto, RequestContext ctx) {
        return staff.setRoles(admin.id(), id, dto.roleKeys(), ctx);
    }

    @AdminOnly("admin_staff.manage")
    @PostMapping("/staff/{id}/suspend")
    StaffMember suspend(AuthenticatedUser admin, @PathVariable UUID id, RequestContext ctx) {
        return staff.suspend(admin.id(), id, ctx);
    }

    @AdminOnly("admin_staff.manage")
    @PostMapping("/staff/{id}/reactivate")
    StaffMember reactivate(AuthenticatedUser admin, @PathVariable UUID id, RequestContext ctx) {
        return staff.reactivate(admin.id(), id, ctx);
    }

    @AdminOnly("admin_staff.manage")
    @PostMapping("/staff/{id}/reset-2fa")
    StaffMember resetTwoFactor(AuthenticatedUser admin, @PathVariable UUID id, RequestContext ctx) {
        return staff.resetTwoFactor(admin.id(), id, ctx);
    }
}
