package com.fynora.report.dto;

import java.time.Instant;
import java.util.List;

/** Yönetim panelinin özet sayıları; yalnızca yetkili olunan kurumların kayıtlarını kapsar. */
public record AdminStatsResponse(
        long publishedLost,
        long publishedFound,
        long pendingReview,
        long pendingClaims,
        long awaitingHandover,
        long returnedItems,
        /** Teslim edilenlerin, teslim edilen ve hâlâ bekleyen buluntulara oranı (0-100); kayıt yoksa null. */
        Integer returnRatePercent,
        List<CategoryCount> topLostCategories,
        List<WaitingItem> longestWaiting,
        /** Yeterli sayıda kullanıcının bildirdiği, yayındaki ilanlar. */
        long flaggedReports) {

    public record CategoryCount(String name, long count) {
    }

    /** Sahibi çıkmamış buluntu ilanı. */
    public record WaitingItem(Long reportId, String title, String location, Instant publishedAt) {
    }
}
