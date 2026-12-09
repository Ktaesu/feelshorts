package com.feelshorts.admin;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feelshorts.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** 기본 설정(관리 기능 꺼짐)에서는 /admin/** 이 아예 없는 것처럼 404 여야 한다. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AdminDisabledIT {

    @Autowired MockMvc mvc;

    @Test
    void adminPathsAreNotFoundWhenDisabled() throws Exception {
        mvc.perform(get("/admin/")).andExpect(status().isNotFound());
        mvc.perform(get("/admin/api/queue/counts")).andExpect(status().isNotFound());
    }
}
