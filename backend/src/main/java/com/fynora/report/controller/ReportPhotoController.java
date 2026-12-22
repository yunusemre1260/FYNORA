package com.fynora.report.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.service.ReportPhotoService;
import com.fynora.report.service.ReportPhotoService.PhotoContent;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

/**
 * İlan fotoğrafı uç noktaları.
 */
@RestController
@RequestMapping("/api/reports/{id}/photos")
public class ReportPhotoController {

    private final ReportPhotoService photoService;

    public ReportPhotoController(ReportPhotoService photoService) {
        this.photoService = photoService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<PhotoResponse>> upload(@PathVariable Long id,
                                                             @RequestPart("file") MultipartFile file,
                                                             @RequestParam(required = false) String caption) {
        PhotoResponse photo = photoService.upload(id, file, caption);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Fotoğraf yüklendi.", photo));
    }

    @GetMapping("/{photoId}")
    public ResponseEntity<byte[]> download(@PathVariable Long id, @PathVariable Long photoId) {
        PhotoContent content = photoService.load(id, photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.bytes().length)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
                .body(content.bytes());
    }

    @DeleteMapping("/{photoId}")
    public ApiResponse<Void> delete(@PathVariable Long id, @PathVariable Long photoId) {
        photoService.delete(id, photoId);
        return ApiResponse.ok();
    }
}
