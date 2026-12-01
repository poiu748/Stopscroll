package com.stopscroll.app.data.remote;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.Header;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface StopScrollApi {
    @GET("api/v1/health")
    Call<HealthResponse> checkHealth();

    @POST("api/v1/auth/register")
    Call<AuthResponse> register(@Body AuthRequest request);

    @POST("api/v1/auth/login")
    Call<AuthResponse> login(@Body LoginRequest request);

    @GET("api/v1/auth/me")
    Call<AccountDto> getAccount(@Header("Authorization") String authorization);

    @POST("api/v1/auth/logout")
    Call<Void> logout(@Header("Authorization") String authorization);

    @GET("api/v1/family/children")
    Call<List<ChildDto>> getChildren(@Header("Authorization") String authorization);

    @POST("api/v1/family/children")
    Call<ChildDto> createChild(
            @Header("Authorization") String authorization,
            @Body CreateChildRequest request
    );

    @GET("api/v1/family/children/{childId}/scores")
    Call<List<ChildScoreDto>> getChildScores(
            @Header("Authorization") String authorization,
            @Path("childId") long childId,
            @Query("days") int days
    );

    @POST("api/v1/me/scores")
    Call<Void> syncMyScores(
            @Header("Authorization") String authorization,
            @Body List<DailyScoreRequest> scores
    );

    @GET("api/v1/family/children/{childId}/usage")
    Call<List<ChildAppUsageDto>> getChildUsage(
            @Header("Authorization") String authorization,
            @Path("childId") long childId,
            @Query("date") String date
    );

    @POST("api/v1/me/usage")
    Call<Void> syncMyUsage(
            @Header("Authorization") String authorization,
            @Body AppUsageSyncRequest request
    );

    @GET("api/v1/family/children/{childId}/limits")
    Call<List<AppLimitDto>> getChildLimits(
            @Header("Authorization") String authorization,
            @Path("childId") long childId
    );

    @PUT("api/v1/family/children/{childId}/limits")
    Call<AppLimitDto> saveChildLimit(
            @Header("Authorization") String authorization,
            @Path("childId") long childId,
            @Body AppLimitRequest request
    );

    @DELETE("api/v1/family/children/{childId}/limits")
    Call<Void> deleteChildLimit(
            @Header("Authorization") String authorization,
            @Path("childId") long childId,
            @Query("packageName") String packageName
    );

    @GET("api/v1/me/limits")
    Call<List<AppLimitDto>> getMyLimits(@Header("Authorization") String authorization);
}
