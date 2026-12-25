package com.schippernaasttilde.collab.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidDisplayName;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidEmail;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.ReturnToPath;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DomainRulesTests {

  @ParameterizedTest
  @ValueSource(strings = {"/", "/w/acme/c/general?thread=1#m2", "/%2F%2Fevil.example"})
  void returnsToPathsOnThisSite(String path) {
    assertThat(ReturnToPath.validateThenCreate(path).get().value()).isEqualTo(path);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://evil.example",
        "//evil.example",
        "/\\evil.example",
        "\\\\evil.example",
        "/\t/evil.example",
        "/a\r\nSet-Cookie: x=y",
        "javascript:alert(1)",
        "evil"
      })
  void neverReturnsToAnotherSite(String path) {
    assertThat(ReturnToPath.validateThenCreate(path).isInvalid()).isTrue();
  }

  @Test
  void comparesEmailAddressesInLowerCase() {
    assertThat(EmailAddress.validateThenCreate(" Ada@Example.com ", 0).get().value())
        .isEqualTo("ada@example.com");
  }

  @Test
  void reportsEveryInvalidFieldTogether() {
    var user =
        User.validateThenCreate(
            new UserId(UUID.randomUUID()),
            new IdentityLink("idp", "x"),
            "nope",
            true,
            " ",
            Instant.EPOCH);

    assertThat(user.getError()).containsExactly(new InvalidEmail(0), new InvalidDisplayName());
  }
}
