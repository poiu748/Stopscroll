package com.stopscroll.app.data.remote;

public final class AuthRequest {
    public final String name;
    public final String email;
    public final String password;
    public final String role;
    public final String parentCode;

    public AuthRequest(String name, String email, String password, String role, String parentCode) {
        this.name = name;
        this.email = email;
        this.password = password;
        this.role = role;
        this.parentCode = parentCode;
    }
}
