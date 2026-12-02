package com.example.demo.photo;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PhotoControllerTest {

    private final PhotoStorage storage = mock(PhotoStorage.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new PhotoController(storage)).build();

    @Test
    void 업로드_URL_발급은_key와_uploadUrl을_돌려준다() throws Exception {
        when(storage.issueUploadUrl("image/png", 1000)).thenReturn(new PhotoStorage.UploadUrl("letters/k.png", "https://s3/u"));

        mvc.perform(post("/photos/upload-url").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/png\",\"contentLength\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("letters/k.png"))
                .andExpect(jsonPath("$.uploadUrl").value("https://s3/u"));
    }

    @Test
    void 잘못된_요청_본문은_400이다() throws Exception {
        mvc.perform(post("/photos/upload-url").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"\",\"contentLength\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 삭제는_204이고_storage에_위임한다() throws Exception {
        mvc.perform(delete("/photos").param("key", "letters/k.png")).andExpect(status().isNoContent());

        verify(storage).delete("letters/k.png");
    }
}
