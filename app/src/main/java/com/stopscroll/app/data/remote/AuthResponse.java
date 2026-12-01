package com.stopscroll.app.data.remote;

public final class AuthResponse {
    private String token;
    private AccountDto account;

    public String getToken() {
        return token;
    }

    public AccountDto getAccount() {
        return account;
    }
}
