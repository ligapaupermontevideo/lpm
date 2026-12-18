package com.liga.admin;

import com.liga.auth.Account;
import com.liga.auth.AccountStore;
import com.liga.auth.Role;
import com.liga.auth.Roles;
import com.liga.auth.SecurityConfig;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * "Usuarios y roles" at {@value #PATH}: everyone who has signed in with
 * Google, with a role picker for each.
 * <p>
 * Only for {@link Role#ADMINISTRADOR}: {@link SecurityConfig} turns everyone
 * else away before this controller runs. The administrators fixed by
 * {@code LIGA_ADMIN_EMAILS} are shown but can't be changed here, and an
 * administrator can't change their own role, so nobody can lock themselves
 * (or the league) out by mistake.
 */
@Controller
public class UsuariosController {

    static final String PATH = "/admin/usuarios";

    private final AccountStore accounts;
    private final Roles roles;

    public UsuariosController(AccountStore accounts, Roles roles) {
        this.accounts = accounts;
        this.roles = roles;
    }

    /**
     * One account as the page shows it. {@code editable} is false for the
     * fixed administrators and for the person looking at the page.
     */
    public record UserRow(String googleId, String name, String email, Role role, boolean editable,
                          String lockedReason, LocalDateTime lastSignIn) {
    }

    @GetMapping(PATH)
    public String usuarios(Model model, @AuthenticationPrincipal OidcUser me) {
        List<UserRow> rows = accounts.all().stream()
                .map(account -> toRow(account, me))
                .toList();
        model.addAttribute("users", rows);
        model.addAttribute("roles", Role.values());
        return "admin-usuarios";
    }

    @PostMapping(PATH + "/rol")
    public String setRole(@RequestParam String cuenta, @RequestParam Role rol,
                          RedirectAttributes redirectAttributes, @AuthenticationPrincipal OidcUser me) {
        Optional<Account> account = accounts.find(cuenta);
        if (account.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Esa cuenta no existe.");
            return "redirect:" + PATH;
        }
        String lockedReason = lockedReason(account.get(), me);
        if (lockedReason != null) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "No se puede cambiar el rol de " + account.get().name() + ": " + lockedReason);
            return "redirect:" + PATH;
        }

        accounts.setRole(cuenta, rol);
        redirectAttributes.addFlashAttribute("changedName", account.get().name());
        redirectAttributes.addFlashAttribute("changedRole", rol.label());
        return "redirect:" + PATH;
    }

    private UserRow toRow(Account account, OidcUser me) {
        String lockedReason = lockedReason(account, me);
        return new UserRow(account.googleId(), account.name(), account.email(), roles.roleOf(account),
                lockedReason == null, lockedReason, account.lastSignIn());
    }

    /** Why this account's role can't be changed from here, or null if it can. */
    private String lockedReason(Account account, OidcUser me) {
        if (roles.isFixedAdmin(account.email())) {
            return "es administrador fijo (LIGA_ADMIN_EMAILS).";
        }
        if (me != null && account.googleId().equals(me.getSubject())) {
            return "es tu propia cuenta.";
        }
        return null;
    }
}
