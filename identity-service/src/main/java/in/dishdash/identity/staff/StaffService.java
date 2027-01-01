package in.dishdash.identity.staff;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.NotificationClient;
import in.dishdash.common.error.AppException;
import in.dishdash.common.jpa.Like;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.web.DbErrors;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.access.AccessService;
import in.dishdash.identity.admin.AdminAuthService;
import in.dishdash.identity.session.SessionService;
import in.dishdash.identity.staff.StaffDtos.Invited;
import in.dishdash.identity.staff.StaffDtos.RoleView;
import in.dishdash.identity.staff.StaffDtos.StaffMember;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import in.dishdash.identity.user.UserService;
import in.dishdash.identity.user.UserStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Admin staff and role assignment. Every change is audited in the same transaction as the change. */
@Slf4j
@Service
@RequiredArgsConstructor
public class StaffService {
    private static final Duration INVITE_VALID = Duration.ofHours(72);

    private final UserRepository users;
    private final RoleRepository roles;
    private final SessionService sessions;
    private final AccessService access;
    private final AdminAuthService adminAuth;
    private final Audit audit;
    private final NotificationClient notifications;
    private final TransactionTemplate tx;

    @Transactional(readOnly = true)
    public Page<StaffMember> list(UserStatus status, String search, PageQuery page) {
        String text = search == null ? "" : search.trim();
        return Page.of(users.findAll(
                        (u, q, cb) -> {
                            List<Predicate> all = new ArrayList<>();
                            all.add(cb.equal(u.get("type"), UserType.ADMIN));
                            if (status != null) all.add(cb.equal(u.get("status"), status));
                            if (!text.isEmpty())
                                all.add(cb.or(
                                        Like.contains(cb, u.get("email"), text),
                                        Like.contains(cb, u.get("name"), text)));
                            return cb.and(all.toArray(Predicate[]::new));
                        },
                        page.pageable(Sort.by("createdAt", "id"))))
                .map(StaffMember::of);
    }

    @Transactional(readOnly = true)
    public List<RoleView> listRoles() {
        Map<UUID, Long> members = roles.memberCounts().stream()
                .collect(Collectors.toMap(RoleRepository.Members::getRoleId, RoleRepository.Members::getMembers));
        return roles.findAllByOrderBySystemDescNameAsc().stream()
                .map(r -> new RoleView(
                        r.getId(),
                        r.getKey(),
                        r.getName(),
                        r.getDescription(),
                        r.isSystem(),
                        r.getPermissions().stream().sorted().toList(),
                        members.getOrDefault(r.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public StaffMember get(UUID id) {
        return StaffMember.of(require(id));
    }

    /**
     * Creates an admin with no password and returns a one-time link to set one. The link is also emailed; until a real
     * email provider exists, the person inviting is the only reliable way to deliver it.
     */
    public Invited invite(UUID actorId, String emailInput, String nameInput, List<String> roleKeys, RequestContext ctx) {
        String email = UserService.normalizeEmail(emailInput);
        String name = nameInput.trim();
        Set<String> grantor = access.get(actorId).permissions();

        StaffMember member = tx.execute(s -> {
            roles.lockStaffChanges();
            List<Role> wanted = resolveRoles(roleKeys);
            assertGrantable(grantor, wanted);
            UserAccount u = new UserAccount(UserType.ADMIN);
            u.setEmail(email);
            u.setName(name);
            u.setRoles(new HashSet<>(wanted));
            try {
                users.saveAndFlush(u);
            } catch (DataIntegrityViolationException e) {
                if (!DbErrors.isUniqueViolation(e)) throw e;
                throw AppException.conflict("EMAIL_IN_USE", "An admin with that email already exists");
            }
            audit.record(entry(actorId, u.getId(), "admin_staff.invited", ctx)
                    .after(fields("email", email, "name", name, "roles", keys(wanted))));
            return StaffMember.of(u);
        });

        String link = adminAuth.issueResetLink(member.id(), INVITE_VALID);
        try {
            notifications.sendEmail(new NotificationClient.Email(
                    email,
                    "You have been invited to the DishDash admin console",
                    "Set your password (valid 72 hours): " + link));
        } catch (RuntimeException e) {
            log.warn("Invite email to a new admin failed: {}", e.getMessage());
        }
        return new Invited(member, link);
    }

    public StaffMember setRoles(UUID actorId, UUID targetId, List<String> roleKeys, RequestContext ctx) {
        assertNotSelf(actorId, targetId);
        Set<String> grantor = access.get(actorId).permissions();
        StaffMember result = tx.execute(s -> {
            roles.lockStaffChanges();
            UserAccount target = require(targetId);
            List<Role> wanted = resolveRoles(roleKeys);
            Set<Role> current = Set.copyOf(target.getRoles());

            // Roles being added and roles being taken away must both be within the actor's own permissions.
            List<Role> changed = new ArrayList<>(wanted);
            changed.removeAll(current);
            current.stream().filter(r -> !wanted.contains(r)).forEach(changed::add);
            assertGrantable(grantor, changed);

            assertSuperAdminRemains(target, keys(wanted).contains(Role.SUPER_ADMIN));
            target.setRoles(new HashSet<>(wanted));
            users.flush();
            audit.record(entry(actorId, targetId, "admin_staff.roles_changed", ctx)
                    .before(fields("roles", keys(current)))
                    .after(fields("roles", keys(wanted))));
            return StaffMember.of(target);
        });
        access.invalidate(targetId);
        return result;
    }

    public StaffMember suspend(UUID actorId, UUID targetId, RequestContext ctx) {
        return changeStatus(actorId, targetId, UserStatus.SUSPENDED, ctx);
    }

    public StaffMember reactivate(UUID actorId, UUID targetId, RequestContext ctx) {
        return changeStatus(actorId, targetId, UserStatus.ACTIVE, ctx);
    }

    private StaffMember changeStatus(UUID actorId, UUID targetId, UserStatus to, RequestContext ctx) {
        assertNotSelf(actorId, targetId);
        Set<String> grantor = access.get(actorId).permissions();
        boolean suspending = to == UserStatus.SUSPENDED;
        UserStatus from = suspending ? UserStatus.ACTIVE : UserStatus.SUSPENDED;
        StaffMember result = tx.execute(s -> {
            roles.lockStaffChanges();
            UserAccount target = require(targetId);
            assertGrantable(grantor, target.getRoles());
            if (target.getStatus() != from)
                throw AppException.conflict(
                        "INVALID_STATE",
                        "Cannot %s an admin who is %s"
                                .formatted(suspending ? "suspend" : "reactivate", target.getStatus()));
            if (suspending) assertSuperAdminRemains(target, false);
            if (users.changeStatus(targetId, UserType.ADMIN, from, to) != 1)
                throw AppException.conflict(
                        "INVALID_STATE", "The admin was changed by someone else, please reload");
            audit.record(entry(
                            actorId, targetId, suspending ? "admin_staff.suspended" : "admin_staff.reactivated", ctx)
                    .before(fields("status", from))
                    .after(fields("status", to)));
            return StaffMember.of(require(targetId));
        });
        if (suspending) sessions.logoutAll(targetId);
        access.invalidate(targetId);
        return result;
    }

    /** For an admin who lost their authenticator: removes 2FA so they can set it up again after signing in. */
    public StaffMember resetTwoFactor(UUID actorId, UUID targetId, RequestContext ctx) {
        assertNotSelf(actorId, targetId);
        Set<String> grantor = access.get(actorId).permissions();
        StaffMember result = tx.execute(s -> {
            roles.lockStaffChanges();
            UserAccount target = require(targetId);
            assertGrantable(grantor, target.getRoles());
            if (!target.isTotpEnabled())
                throw AppException.conflict("TOTP_NOT_ENABLED", "Two-factor is not enabled for this admin");
            users.setTotp(targetId, null, false);
            audit.record(entry(actorId, targetId, "admin_staff.totp_reset", ctx));
            return StaffMember.of(require(targetId));
        });
        sessions.logoutAll(targetId);
        access.invalidate(targetId);
        return result;
    }

    private UserAccount require(UUID id) {
        return users.findByIdAndType(id, UserType.ADMIN)
                .orElseThrow(() -> AppException.notFound("STAFF_NOT_FOUND", "Admin not found"));
    }

    private static void assertNotSelf(UUID actorId, UUID targetId) {
        if (actorId.equals(targetId))
            throw AppException.conflict(
                    "CANNOT_MODIFY_SELF", "You cannot change your own access; ask another admin");
    }

    private List<Role> resolveRoles(List<String> requested) {
        Set<String> unique = new LinkedHashSet<>(requested);
        List<Role> found = roles.findByKeyIn(unique);
        List<String> missing = StaffRules.unknownRoleKeys(unique, found);
        if (!missing.isEmpty()) throw AppException.badRequest("UNKNOWN_ROLE", "Unknown role", missing);
        return found;
    }

    private static void assertGrantable(Set<String> grantor, Collection<Role> affected) {
        if (!StaffRules.rolesBeyondGrantor(grantor, affected).isEmpty())
            throw AppException.forbidden(
                    "ROLE_NOT_GRANTABLE", "You can only manage roles whose permissions you hold yourself");
    }

    private void assertSuperAdminRemains(UserAccount target, boolean staysSuper) {
        boolean isActiveSuper = target.isActive() && keys(target.getRoles()).contains(Role.SUPER_ADMIN);
        if (isActiveSuper
                && StaffRules.wouldLeaveNoSuperAdmin(
                        true, staysSuper, users.countOtherActiveWithRole(Role.SUPER_ADMIN, target.getId())))
            throw AppException.conflict(
                    "LAST_SUPER_ADMIN", "There must always be at least one active Super Admin");
    }

    private static List<String> keys(Collection<Role> r) {
        return List.copyOf(r.stream().map(Role::getKey).collect(Collectors.toCollection(TreeSet::new)));
    }

    private static AuditEntry entry(UUID actorId, UUID targetId, String action, RequestContext ctx) {
        return AuditEntry.admin(actorId, action, ctx).target("admin_user", targetId);
    }
}
