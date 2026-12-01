package com.stopscroll.app.data.remote;

import android.content.Context;

import com.google.gson.Gson;
import com.stopscroll.app.data.local.FamilyLimitCacheDao;
import com.stopscroll.app.data.local.FamilyLimitCacheEntity;
import com.stopscroll.app.data.local.StopScrollDatabase;

import java.io.IOException;
import java.util.List;
import java.util.ArrayList;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public final class StopScrollRepository {
    private static final Gson GSON = new Gson();

    private final StopScrollApi api;
    private final SessionStore sessionStore;
    private final FamilyLimitCacheDao familyLimitCacheDao;

    public StopScrollRepository(Context context) {
        sessionStore = new SessionStore(context);
        ApiClient.initialize(sessionStore);
        api = ApiClient.getApi();
        familyLimitCacheDao = StopScrollDatabase.getInstance(context).familyLimitCacheDao();
    }

    public SessionStore getSessionStore() {
        return sessionStore;
    }

    public FamilyLimitCacheDao getFamilyLimitCacheDao() {
        return familyLimitCacheDao;
    }

    public void cacheLimits(long childId, List<AppLimitDto> limits) {
        List<FamilyLimitCacheEntity> cache = new ArrayList<>();
        List<FamilyLimitCacheEntity> existingLimits = familyLimitCacheDao.getForChild(childId);
        long updatedAt = System.currentTimeMillis();
        for (AppLimitDto limit : limits) {
            FamilyLimitCacheEntity existing = existingLimits.stream()
                    .filter(cached -> cached.packageName.equals(limit.getPackageName()))
                    .findFirst()
                    .orElse(null);
            String blockedDate = existing == null ? null : existing.blockedDate;
            cache.add(new FamilyLimitCacheEntity(
                    childId,
                    limit.getPackageName(),
                    limit.getAppName(),
                    limit.getLimitMinutes(),
                    limit.isLimited(),
                    updatedAt,
                    blockedDate
            ));
        }
        familyLimitCacheDao.deleteForChild(childId);
        familyLimitCacheDao.upsertAll(cache);
    }

    public void cacheLimit(long childId, AppLimitDto limit) {
        FamilyLimitCacheEntity existing = familyLimitCacheDao.getForChild(childId).stream()
                .filter(cached -> cached.packageName.equals(limit.getPackageName()))
                .findFirst()
                .orElse(null);
        String blockedDate = existing == null ? null : existing.blockedDate;
        familyLimitCacheDao.upsert(new FamilyLimitCacheEntity(
                childId,
                limit.getPackageName(),
                limit.getAppName(),
                limit.getLimitMinutes(),
                limit.isLimited(),
                System.currentTimeMillis(),
                blockedDate
        ));
    }

    public void register(AuthRequest request, ApiCallback<AuthResponse> callback) {
        enqueue(api.register(request), response -> {
            sessionStore.save(response.getToken(), response.getAccount());
            callback.onSuccess(response);
        }, callback);
    }

    public void login(LoginRequest request, ApiCallback<AuthResponse> callback) {
        enqueue(api.login(request), response -> {
            sessionStore.save(response.getToken(), response.getAccount());
            callback.onSuccess(response);
        }, callback);
    }

    public void logout(ApiCallback<Void> callback) {
        enqueue(api.logout(bearerToken()), ignored -> {
            sessionStore.clear();
            callback.onSuccess(null);
        }, new ApiCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
            }

            @Override
            public void onError(String message) {
                sessionStore.clear();
                callback.onSuccess(null);
            }
        });
    }

    public void getChildren(ApiCallback<List<ChildDto>> callback) {
        enqueue(api.getChildren(bearerToken()), callback::onSuccess, callback);
    }

    public void createChild(CreateChildRequest request, ApiCallback<ChildDto> callback) {
        enqueue(api.createChild(bearerToken(), request), callback::onSuccess, callback);
    }

    public void getChildScores(long childId, int days, ApiCallback<List<ChildScoreDto>> callback) {
        enqueue(api.getChildScores(bearerToken(), childId, days), callback::onSuccess, callback);
    }

    public void syncMyScores(List<DailyScoreRequest> scores, ApiCallback<Void> callback) {
        enqueue(api.syncMyScores(bearerToken(), scores), ignored -> callback.onSuccess(null), callback);
    }

    public void getChildUsage(long childId, String date, ApiCallback<List<ChildAppUsageDto>> callback) {
        enqueue(api.getChildUsage(bearerToken(), childId, date), callback::onSuccess, callback);
    }

    public void syncMyUsage(AppUsageSyncRequest request, ApiCallback<Void> callback) {
        enqueue(api.syncMyUsage(bearerToken(), request), ignored -> callback.onSuccess(null), callback);
    }

    public void getChildLimits(long childId, ApiCallback<List<AppLimitDto>> callback) {
        enqueue(api.getChildLimits(bearerToken(), childId), callback::onSuccess, callback);
    }

    public void getMyLimits(ApiCallback<List<AppLimitDto>> callback) {
        enqueue(api.getMyLimits(bearerToken()), callback::onSuccess, callback);
    }

    public void saveChildLimit(
            long childId,
            AppLimitRequest request,
            ApiCallback<AppLimitDto> callback
    ) {
        enqueue(api.saveChildLimit(bearerToken(), childId, request), callback::onSuccess, callback);
    }

    public void deleteChildLimit(long childId, String packageName, ApiCallback<Void> callback) {
        enqueue(
                api.deleteChildLimit(bearerToken(), childId, packageName),
                ignored -> callback.onSuccess(null),
                callback
        );
    }

    private String bearerToken() {
        String token = sessionStore.getToken();
        return token == null ? "" : "Bearer " + token;
    }

    private static <T> void enqueue(
            Call<T> call,
            SuccessHandler<T> successHandler,
            ApiCallback<?> callback
    ) {
        call.enqueue(new Callback<>() {
            @Override
            public void onResponse(Call<T> call, Response<T> response) {
                if (!response.isSuccessful()) {
                    callback.onError(parseError(response));
                    return;
                }
                try {
                    successHandler.onSuccess(response.body());
                } catch (RuntimeException exception) {
                    callback.onError("Réponse serveur invalide. Réessayez.");
                }
            }

            @Override
            public void onFailure(Call<T> call, Throwable throwable) {
                callback.onError(
                        throwable instanceof IOException
                                ? "Serveur inaccessible. Vérifiez le réseau et l’adresse de l’API."
                                : "Erreur de communication avec le serveur."
                );
            }
        });
    }

    private static String parseError(Response<?> response) {
        if (response.errorBody() != null) {
            try {
                ApiErrorResponse error = GSON.fromJson(
                        response.errorBody().string(),
                        ApiErrorResponse.class
                );
                if (error != null && error.getMessage() != null && !error.getMessage().isBlank()) {
                    return error.getMessage();
                }
            } catch (IOException ignored) {
                return "Erreur serveur (" + response.code() + ").";
            }
        }
        return "Erreur serveur (" + response.code() + ").";
    }

    private interface SuccessHandler<T> {
        void onSuccess(T value);
    }
}
