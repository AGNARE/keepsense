package com.keepsense.identity.api;

import com.keepsense.identity.service.UserAdminService;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Управление пользователями: приглашение, блокировка, роль, сброс пароля (UX-HR-7). */
@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasAuthority('user.manage')")
public class UserController {

    private final UserAdminService userAdminService;
    private final CurrentUserProvider currentUserProvider;

    public UserController(UserAdminService userAdminService, CurrentUserProvider currentUserProvider) {
        this.userAdminService = userAdminService;
        this.currentUserProvider = currentUserProvider;
    }

    public record InviteRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            @NotNull Role role,
            UUID managerId,
            UUID departmentId,
            String position,
            com.keepsense.org.domain.Grade grade,
            BigDecimal salary,
            LocalDate hireDate) {}

    public record InviteResponse(UUID userId, UUID employeeId, String activationPath) {}

    public record RoleRequest(@NotNull Role role) {}

    public record LinkResponse(String path) {}

    @GetMapping
    public List<UserAdminService.UserView> list() {
        return userAdminService.list(currentUserProvider.requireOrganizationId());
    }

    @PostMapping("/invite")
    public ResponseEntity<InviteResponse> invite(@Valid @RequestBody InviteRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        var result = userAdminService.invite(
                principal.organizationId(),
                new UserAdminService.InviteCommand(
                        request.fullName(),
                        request.email(),
                        request.role(),
                        request.managerId(),
                        request.departmentId(),
                        request.position(),
                        request.grade(),
                        request.salary(),
                        request.hireDate()),
                principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new InviteResponse(result.userId(), result.employeeId(), result.activationPath()));
    }

    @PostMapping("/{id}/block")
    public ResponseEntity<Void> block(@PathVariable UUID id) {
        AuthPrincipal principal = currentUserProvider.require();
        userAdminService.block(principal.organizationId(), id, principal.userId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/unblock")
    public ResponseEntity<Void> unblock(@PathVariable UUID id) {
        AuthPrincipal principal = currentUserProvider.require();
        userAdminService.unblock(principal.organizationId(), id, principal.userId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/role")
    public ResponseEntity<Void> changeRole(@PathVariable UUID id, @Valid @RequestBody RoleRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        userAdminService.changeRole(principal.organizationId(), id, request.role(), principal.userId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reset-password")
    public LinkResponse resetPassword(@PathVariable UUID id) {
        AuthPrincipal principal = currentUserProvider.require();
        return new LinkResponse(
                userAdminService.resetPassword(principal.organizationId(), id, principal.userId()));
    }
}
