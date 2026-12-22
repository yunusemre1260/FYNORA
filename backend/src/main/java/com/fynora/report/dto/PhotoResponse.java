package com.fynora.report.dto;

import com.fynora.report.entity.ReportPhoto;

/**
 * İlan fotoğrafı meta verisi. Dosya içeriği ayrı uç noktadan servis edilir.
 */
public record PhotoResponse(
        Long id,
        String contentType,
        String caption,
        Integer displayOrder,
        String url) {

    public static PhotoResponse of(ReportPhoto photo) {
        return new PhotoResponse(
                photo.getId(),
                photo.getContentType(),
                photo.getCaption(),
                photo.getDisplayOrder(),
                "/api/reports/" + photo.getItemReport().getId() + "/photos/" + photo.getId());
    }
}
