package io.github.mtaneja29.ecrp.service;

import java.io.IOException;

import org.springframework.web.multipart.MultipartFile;

import io.github.mtaneja29.ecrp.dto.UploadReceipt;

public interface UploadService {

    UploadReceipt load(MultipartFile theFile) throws IOException;
}
