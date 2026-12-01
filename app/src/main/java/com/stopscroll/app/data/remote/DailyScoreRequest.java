package com.stopscroll.app.data.remote;

public final class DailyScoreRequest {
    public final String date;
    public final int points;

    public DailyScoreRequest(String date, int points) {
        this.date = date;
        this.points = points;
    }
}
