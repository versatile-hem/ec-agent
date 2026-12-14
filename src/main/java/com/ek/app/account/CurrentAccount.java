package com.ek.app.account;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** The account of whoever made this request. All seller data is read and written through its id. */
@Component
@RequiredArgsConstructor
public class CurrentAccount {

    private final AccountService accounts;

    public Account get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            throw new IllegalStateException("Not signed in");
        }
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        return accounts.findOrCreate(auth.getName(), admin ? Account.ROLE_ADMIN : Account.ROLE_SELLER);
    }

    public Long id() {
        return get().getId();
    }
}
