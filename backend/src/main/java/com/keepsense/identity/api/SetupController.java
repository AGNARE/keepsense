package com.keepsense.identity.api;

import com.keepsense.identity.service.AuthService;
import com.keepsense.identity.service.MeService;
import com.keepsense.identity.service.SessionService;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.config.AppProperties;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.Role;
import com.keepsense.identity.domain.User;
import com.keepsense.identity.repo.UserRepository;
import com.keepsense.identity.service.PasswordPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Первый запуск: создание организации и владельца (раздел 3.6). После создания {@code /setup} отдаёт 404. */
@RestController
@RequestMapping("/api/v1/setup")
public class SetupController {

    private final OrgFacade orgFacade;
    private final AuthService authService;
    private final UserRepository userRepository;
    private final PasswordPolicy passwordPolicy;
    private final SessionService sessionService;
    private final MeService meService;
    private final AppProperties properties;

    public SetupController(
            OrgFacade orgFacade,
            AuthService authService,
            UserRepository userRepository,
            PasswordPolicy passwordPolicy,
            SessionService sessionService,
            MeService meService,
            AppProperties properties) {
        this.orgFacade = orgFacade;
        this.authService = authService;
        this.userRepository = userRepository;
        this.passwordPolicy = passwordPolicy;
        this.sessionService = sessionService;
        this.meService = meService;
        this.properties = properties;
    }

    public record SetupStatus(boolean configured) {}

    public record SetupRequest(
            @NotBlank @Size(max = 200) String organizationName,
            @Size(min = 3, max = 3) String currency,
            @Size(max = 64) String timezone,
            @NotBlank @Size(max = 200) String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 10, max = 200) String password) {}

    @GetMapping("/status")
    public SetupStatus status() {
        return new SetupStatus(orgFacade.findOrganization().isPresent());
    }

    @PostMapping
    public ResponseEntity<MeResponse> setup(
            @Valid @RequestBody SetupRequest request, HttpServletRequest httpRequest, HttpServletResponse response) {
        if (!properties.getOrganization().isBootstrapEnabled()) {
            throw ApiException.notFound("Создание организации отключено");
        }
        if (orgFacade.findOrganization().isPresent()) {
            throw ApiException.notFound("Организация уже создана");
        }
        passwordPolicy.validate(request.password(), request.email());
        java.util.UUID organizationId = orgFacade.bootstrapOrganization(new OrgFacade.BootstrapCommand(
                request.organizationName(),
                request.currency() == null ? "KGS" : request.currency(),
                request.timezone() == null ? "Asia/Bishkek" : request.timezone(),
                request.fullName(),
                request.email()));
        OrgFacade.EmployeeInfo ownerEmployee = orgFacade
                .findEmployeeByEmail(organizationId, request.email())
                .orElseThrow(() -> ApiException.notFound("Владелец не создан"));
        User owner = authService.createUser(organizationId, ownerEmployee.id(), request.email(), Role.OWNER);
        authService.setInitialPassword(owner, request.password());
        AuthPrincipal principal = authService.toPrincipal(owner);
        sessionService.authenticate(principal, httpRequest, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(meService.build(principal));
    }

}
