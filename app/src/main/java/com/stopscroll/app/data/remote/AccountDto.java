package com.stopscroll.app.data.remote;

public final class AccountDto {
    private long id;
    private String name;
    private String email;
    private String role;
    private String familyCode;
    private String parentName;

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public String getFamilyCode() {
        return familyCode;
    }

    public String getParentName() {
        return parentName;
    }
}
