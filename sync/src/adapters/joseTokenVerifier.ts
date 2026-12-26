import { createRemoteJWKSet, errors, jwtVerify } from "jose";
import { z } from "zod";
import { type TokenVerifier, Unavailable, type VerifiedToken } from "../application/ports.js";

const KEYS_CACHED_MS = 10 * 60 * 1_000;

/** The subject of a service token is no user id, so services cannot open documents. */
const claims = z.object({ sub: z.uuid(), name: z.string().default(""), exp: z.number() });

export class JoseTokenVerifier implements TokenVerifier {
  private readonly keys;

  constructor(
    jwksUrl: string,
    private readonly issuer: string,
  ) {
    this.keys = createRemoteJWKSet(new URL(jwksUrl), { cacheMaxAge: KEYS_CACHED_MS });
  }

  async verify(token: string): Promise<VerifiedToken | null> {
    try {
      const { payload } = await jwtVerify(token, this.keys, {
        issuer: this.issuer,
        audience: "collab",
        algorithms: ["ES256"],
        requiredClaims: ["exp", "sub"],
        clockTolerance: 5,
      });
      const user = claims.safeParse(payload);
      if (!user.success) return null;
      return { userId: user.data.sub, name: user.data.name, expiresAt: user.data.exp };
    } catch (error) {
      if (isAboutTheToken(error)) return null;
      throw new Unavailable("Cannot get the keys to check tokens", { cause: error });
    }
  }
}

/** Everything else is about getting the keys: a timeout, an error from Auth, or no connection. */
const isAboutTheToken = (error: unknown) =>
  error instanceof errors.JWTExpired ||
  error instanceof errors.JWTClaimValidationFailed ||
  error instanceof errors.JWTInvalid ||
  error instanceof errors.JWSInvalid ||
  error instanceof errors.JWSSignatureVerificationFailed ||
  error instanceof errors.JOSEAlgNotAllowed ||
  error instanceof errors.JOSENotSupported ||
  error instanceof errors.JWKSNoMatchingKey;
