package com.stopscroll.app.data.remote;

public interface ApiCallback<T> {
    void onSuccess(T value);

    void onError(String message);
}
