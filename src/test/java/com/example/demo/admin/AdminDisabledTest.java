package com.example.demo.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 운영에 ADMIN_PASSWORD를 넣지 않으면 관리자 화면은 없는 주소처럼 404여야 한다(빈 비밀번호로 열리지 않게). */
@SpringBootTest(properties = "app.admin.password=")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminDisabledTest {

    @Autowired MockMvcTester mvc;

    @Test
    void 비밀번호가_없으면_관리자_화면은_404다() {
        String emptyPassword = "Basic " + Base64.getEncoder().encodeToString("admin:".getBytes(StandardCharsets.UTF_8));
        assertThat(mvc.get().uri("/api/admin").exchange()).hasStatus(404);
        assertThat(mvc.get().uri("/api/admin").header("Authorization", emptyPassword).exchange()).hasStatus(404);
        assertThat(mvc.post().uri("/api/admin/maps/00000000-0000-0000-0000-000000000000/letters/1/delete")
                .header("Authorization", emptyPassword).header("Host", "milero.kr").header("Origin", "https://milero.kr")
                .exchange()).hasStatus(404);
    }
}
