package com.schippernaasttilde.collab.assets;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@PostgresTest
class AssetsWithoutRedisOrStorageTests {

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;

  @Test
  void announcesAnUploadButCannotCompleteIt() throws Exception {
    var user = UUID.randomUUID();
    var workspace = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.users (id, idp_issuer, idp_subject, email, display_name, updated_at)
            values (:id, 'test', 'x', 'x@example.com', 'Test', now())
            """)
        .param("id", user)
        .update();
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, updated_at)
            values (:id, 'Acme', 'no-redis', :id, now())
            """)
        .param("id", workspace)
        .update();
    jdbc.sql("insert into auth.workspace_members values (?, ?, 'MEMBER', null, now())")
        .params(workspace, user)
        .update();
    var token =
        "Bearer "
            + signer
                .accessToken(new UserId(user), new SessionId(UUID.randomUUID()), "Test", Map.of())
                .value();

    var announced =
        mvc.post()
            .uri("/api/v1/assets/uploads")
            .header(HttpHeaders.AUTHORIZATION, token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"workspaceId": "%s", "ownerType": "USER", "ownerId": "%s", "fileName": "a.png",
                 "contentType": "image/png", "sizeBytes": 5}
                """
                    .formatted(workspace, user))
            .exchange();
    assertThat(announced).hasStatus(201);

    String id = JsonPath.read(announced.getResponse().getContentAsString(), "$.assetId");
    assertThat(
            mvc.post()
                .uri("/api/v1/assets/" + id + "/complete")
                .header(HttpHeaders.AUTHORIZATION, token))
        .hasStatus(503)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("UNAVAILABLE");
  }
}
