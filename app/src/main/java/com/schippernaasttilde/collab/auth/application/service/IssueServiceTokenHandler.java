package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidClient;
import com.schippernaasttilde.collab.auth.application.port.in.IssueServiceToken;
import com.schippernaasttilde.collab.auth.application.port.out.ServiceClients;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import io.vavr.control.Either;
import java.util.Map;

public class IssueServiceTokenHandler implements IssueServiceToken {

  private final ServiceClients clients;
  private final TokenSigner signer;

  public IssueServiceTokenHandler(ServiceClients clients, TokenSigner signer) {
    this.clients = clients;
    this.signer = signer;
  }

  @Override
  public Either<AuthFailure, ServiceToken> issue(String clientId, String clientSecret) {
    if (!clients.matches(clientId, clientSecret)) {
      return Either.left(new InvalidClient());
    }
    var token = signer.serviceToken(clientId);
    return Either.right(new ServiceToken(token.value(), token.timeToLive()));
  }

  @Override
  public Map<String, Object> publicKeys() {
    return signer.publicKeys();
  }
}
