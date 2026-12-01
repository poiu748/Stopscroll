package com.stopscroll.api.account;

public record AccountResponse(
        long id,
        String name,
        String email,
        AccountRole role,
        String familyCode,
        String parentName
) {
}
