package com.stopscroll.api.account;

public record RegisterRequest(
        String name,
        String email,
        String password,
        AccountRole role,
        String parentCode
) {
}
