package com.stopscroll.app.data.remote;

import com.stopscroll.app.BuildConfig;

import okhttp3.OkHttpClient;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public final class ApiClient {
    private static volatile StopScrollApi api;
    private static volatile SessionStore sessionStore;

    private ApiClient() {
    }

    public static StopScrollApi getApi() {
        if (api == null) {
            synchronized (ApiClient.class) {
                if (api == null) {
                    api = new Retrofit.Builder()
                            .baseUrl(BuildConfig.API_BASE_URL)
                            .client(new OkHttpClient.Builder()
                                    .addInterceptor(chain -> {
                                        okhttp3.Request request = chain.request();
                                        SessionStore store = sessionStore;
                                        String token = store == null ? null : store.getToken();
                                        if (token != null && request.header("Authorization") == null) {
                                            request = request.newBuilder()
                                                    .header("Authorization", "Bearer " + token)
                                                    .build();
                                        }
                                        return chain.proceed(request);
                                    })
                                    .build())
                            .addConverterFactory(GsonConverterFactory.create())
                            .build()
                            .create(StopScrollApi.class);
                }
            }
        }
        return api;
    }

    public static void initialize(SessionStore store) {
        synchronized (ApiClient.class) {
            sessionStore = store;
        }
    }
}
