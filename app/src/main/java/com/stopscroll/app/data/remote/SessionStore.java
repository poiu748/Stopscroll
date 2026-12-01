package com.stopscroll.app.data.remote;

import android.content.Context;
import android.content.SharedPreferences;

public final class SessionStore {
    private static final String PREFERENCES = "stopscroll_session";
    private static final String TOKEN = "token";
    private static final String ACCOUNT_ID = "account_id";
    private static final String NAME = "name";
    private static final String EMAIL = "email";
    private static final String ROLE = "role";
    private static final String FAMILY_CODE = "family_code";
    private static final String PARENT_NAME = "parent_name";

    private final SharedPreferences preferences;

    public SessionStore(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    public synchronized void save(String token, AccountDto account) {
        preferences.edit()
                .putString(TOKEN, token)
                .putLong(ACCOUNT_ID, account.getId())
                .putString(NAME, account.getName())
                .putString(EMAIL, account.getEmail())
                .putString(ROLE, account.getRole())
                .putString(FAMILY_CODE, account.getFamilyCode())
                .putString(PARENT_NAME, account.getParentName())
                .apply();
    }

    public synchronized String getToken() {
        return preferences.getString(TOKEN, null);
    }

    public synchronized StoredAccount getAccount() {
        String role = preferences.getString(ROLE, null);
        if (role == null || getToken() == null) {
            return null;
        }
        return new StoredAccount(
                preferences.getLong(ACCOUNT_ID, 0),
                preferences.getString(NAME, ""),
                preferences.getString(EMAIL, ""),
                role,
                preferences.getString(FAMILY_CODE, null),
                preferences.getString(PARENT_NAME, null)
        );
    }

    public synchronized void clear() {
        preferences.edit().clear().apply();
    }

    public static final class StoredAccount {
        public final long id;
        public final String name;
        public final String email;
        public final String role;
        public final String familyCode;
        public final String parentName;

        private StoredAccount(
                long id,
                String name,
                String email,
                String role,
                String familyCode,
                String parentName
        ) {
            this.id = id;
            this.name = name;
            this.email = email;
            this.role = role;
            this.familyCode = familyCode;
            this.parentName = parentName;
        }
    }
}
