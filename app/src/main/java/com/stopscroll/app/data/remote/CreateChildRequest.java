package com.stopscroll.app.data.remote;

public final class CreateChildRequest {
    public final String name;
    public final String email;
    public final String password;

    public CreateChildRequest(String name, String email, String password) {
        this.name = name;
        this.email = email;
        this.password = password;
    }
}
