package com.realestate.transaction.controller;

import com.realestate.transaction.region.LegalDongLoader;
import jakarta.validation.constraints.NotBlank;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 지역(법정동) 자료 파일을 넣는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/legal-dongs")
@RequiredArgsConstructor
public class RegionAdminController {

    private final LegalDongLoader legalDongLoader;

    /**
     * 법정동 파일(국토교통부_전국 법정동, csv)을 legal_dong 에 넣는다. 있던 줄은 모두 지우고 다시 넣는다.
     * 2만 줄 남짓이라 수십 초면 끝나고, 넣은 줄 수(count)를 돌려준다. 파일이 없거나 다른 파일이면 400.
     *
     * @param file 서버에서 본 파일 경로. 예: C:/data/legal-dong/legal-dongs.csv
     */
    @PostMapping("/load")
    public LegalDongLoader.Result load(@RequestParam @NotBlank String file) {
        try {
            return legalDongLoader.load(Path.of(file));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
