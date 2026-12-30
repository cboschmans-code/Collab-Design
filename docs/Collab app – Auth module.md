# Collab app – Auth module

Dec 21, 2026

## Summary

The Auth module signs users in through Keycloak, keeps the user and workspace records, and issues the JWTs every other part of the system trusts. It is the `auth` package of the Spring Modulith app and owns the `auth` PostgreSQL schema. Shared rules (token format, roles, Redis keys, topics) are in **Collab app – shared contracts and conventions**; this doc does not repeat them. Errors follow [Use Vavr for domain validation and use case results](adr/261223-use-vavr-for-domain-validation-and-use-case-results.md).

## Responsibilities

- OIDC sign-in against Keycloak (authorization code flow with PKCE), sign-out, and Keycloak back-channel logout.
- Just-in-time user provisioning from Keycloak claims on first sign-in.
- Sessions, refresh-token rotation and access-token issuing (ES256 JWTs) with the JWKS endpoint.
- Client-credentials tokens for canvas sync.
- Workspaces, membership, workspace roles, invitations, and the workspace legal-hold flag.
- An audit log of membership, role and legal-hold changes.
- Publishing `auth:access-changed` (Redis) and `collab.workspaces.v1` events (Kafka) when access changes.

## Non-goals

- Passwords, MFA or user registration: Keycloak handles these.
- Channel membership (Messaging) and document sharing (Canvas).
- SCIM or directory sync in v1; users appear on first sign-in or when invited by email.

## Dependencies

| Direction | Party | How | For |
| --- | --- | --- | --- |
| Calls | Keycloak | OIDC over HTTPS | Sign-in, token refresh against Keycloak, logout |
| Calls | PostgreSQL `auth` schema | JPA | Users, workspaces, members, invitations, audit |
| Calls | Redis | Lettuce | Sessions, refresh tokens, login state, `auth:access-changed` |
| Publishes | Kafka `collab.workspaces.v1` | Modulith externalization | Membership and workspace lifecycle |
| Called by | Web app | REST | Sign-in, profile, workspace admin |
| Called by | Messaging, Canvas, Assets, Worker modules | `auth` module API, in process | Roles, membership, user profiles |
| Called by | Canvas sync | REST (`/api/v1/auth/token`, JWKS) | Service token, key set |

The `auth` module depends only on `shared`. Every other module may depend on `auth`’s API.

## Module API

Other modules use only these types from the `auth` root package:

```java
public interface WorkspaceDirectory {
    Optional<WorkspaceRole> roleOf(UUID userId, UUID workspaceId);
    boolean isMember(UUID userId, UUID workspaceId);
    boolean shareWorkspace(UUID userId, UUID otherUserId);
    boolean isUnderLegalHold(UUID workspaceId);
    Optional<String> slugOf(UUID workspaceId);                  // empty for a deleted workspace
    List<UUID> memberIdsEvenIfDeleted(UUID workspaceId);        // only to tell them about it
    List<UserSummary> users(Collection<UUID> userIds);          // max 500 ids
    List<UUID> memberIds(UUID workspaceId);
    List<UUID> workspaceIds(UUID userId);                       // from the database: a token may not list new ones yet
}

// WorkspaceRetention and AuditApi, for the Worker, are in the Worker doc under Retention.

public enum WorkspaceRole { OWNER, ADMIN, MEMBER, GUEST }

public record UserSummary(UUID id, String displayName, String email,
                          UUID avatarAssetId, String timezone, boolean active) {}

// Application events, published in the same transaction as the change.
// All are @Externalized to collab.workspaces.v1 keyed by workspaceId.
public record MemberAdded(UUID eventId, Instant occurredAt, UUID workspaceId, UUID userId, WorkspaceRole role, UUID actorId) {}
public record MemberRemoved(UUID eventId, Instant occurredAt, UUID workspaceId, UUID userId, UUID actorId) {}
public record RoleChanged(UUID eventId, Instant occurredAt, UUID workspaceId, UUID userId, WorkspaceRole role, UUID actorId) {}
public record WorkspaceDeleted(UUID eventId, Instant occurredAt, UUID workspaceId, UUID actorId) {}
```

The current user comes from `shared.security.CurrentUser`, built from the validated JWT; modules never call Auth to find out who is calling.

## Domain model and ports

### Aggregates

| Aggregate | Identity | Holds | Invariants |
| --- | --- | --- | --- |
| `User` | `UserId` | Identity link (`issuer`, `subject`), `EmailAddress` and whether Keycloak verified it, `DisplayName`, avatar asset id, time zone, status | Identity link never changes; email unique (checked by repository); a disabled user cannot sign in |
| `Workspace` | `WorkspaceId` | Name, `WorkspaceSlug`, legal hold (reason, set by, set at), deleted flag | Slug unique and immutable; cannot be deleted under legal hold; a deleted workspace accepts no changes |
| `Membership` | (`WorkspaceId`, `UserId`) | `WorkspaceRole`, invited by, joined at | Role changes only through `changeRole`; only an owner grants or removes `OWNER` (`RolePolicy`) |
| `Invitation` | `InvitationId` | Workspace, email, role, expiry, accepted or revoked | Can be accepted once, only before expiry, only by a user with the same email |
| `Session` | `SessionId` | User, Keycloak `sid`, encrypted Keycloak refresh token, the current refresh token (hash, and encrypted for the grace window), hashes retired within the grace window, timestamps | A retired token presented after the grace window revokes the session; TTL slides on refresh |

`Membership` is its own aggregate rather than a list inside `Workspace`, so a workspace with thousands of members is never loaded whole, and two admins editing different members do not conflict.

Value objects: `EmailAddress`, `DisplayName`, `WorkspaceSlug`, `WorkspaceName`, `Timezone`, `Role` (the domain’s own copy of the API’s `WorkspaceRole`), `RefreshTokenHash`, `IdentityLink`, `ReturnToPath` (same-origin relative paths only).

`User`, `Workspace`, `Membership`, `Invitation` and the value objects are created through `validateThenCreate`. Methods that an invariant can refuse, such as `changeRole`, return `Either<AuthError, Void>`.

Domain events are one sealed type, `WorkspaceEvent`: `Created`, `Renamed`, `Deleted`, `Restored`, `LegalHoldChanged`, `MemberJoined`, `MemberLeft`, `MemberRoleChanged`, `InvitationSent`, `InvitationRevoked`, `InvitationAccepted`. `WorkspaceEventRecorder` turns each into an audit entry and, where other modules need it, an integration event, so a change cannot miss its audit entry.

### Errors

Expected failures are one sealed hierarchy in `domain.error`. No error carries an email address, token or code, because errors may be logged.

```java
public sealed interface AuthError {
    sealed interface InvalidInput extends AuthError {
        record InvalidWorkspaceName() implements InvalidInput {}
        record InvalidSlug() implements InvalidInput {}
        record InvalidDisplayName() implements InvalidInput {}
        record InvalidTimezone() implements InvalidInput {}
        record InvalidLegalHoldReason() implements InvalidInput {}
        record InvalidEmail(int index) implements InvalidInput {}   // position in the request
        record InvalidReturnTo() implements InvalidInput {}
    }
    record InvalidRequest(List<InvalidInput> errors) implements AuthError {} // the failed Validation, as one Left

    sealed interface SignInError extends AuthError {
        record LoginExpired() implements SignInError {}
        record UserDisabled() implements SignInError {}
        record SessionInvalid() implements SignInError {}
        record SessionRevoked() implements SignInError {}           // a retired token was reused
        record InvalidClient() implements SignInError {}
        record InvalidLogoutToken() implements SignInError {}
        record EmailInUse() implements SignInError {}               // by a user with another identity link
    }
    sealed interface WorkspaceError extends AuthError {
        record NotFound() implements WorkspaceError {}              // workspace, member, invitation or session; also when not visible
        record NotPermitted() implements WorkspaceError {}
        record SlugTaken() implements WorkspaceError {}
        record LastOwner() implements WorkspaceError {}
        record LegalHold() implements WorkspaceError {}
    }
}
```

### Domain services

- `OwnershipPolicy` – given the current owner count, decides whether a removal, demotion or leave is allowed; returns `Left(LastOwner)` when it is not.
- `RolePolicy` – which actor role may grant, change or remove which target role (the roles table in the shared contracts doc); returns `Left(NotPermitted)` when it may not.
- `RefreshTokenRotation` – decides the outcome of a presented token: valid, within the grace window, reused (revoke), unknown.

### Application services (inbound ports)

| Port (`application.port.in`) | Use cases | Service |
| --- | --- | --- |
| `StartLoginUseCase` | `StartLogin`: where to sign in at Keycloak, and the login cookie | `StartLoginHandler` |
| `CompleteLoginUseCase` | `CompleteLogin`: back from Keycloak: provisions the user and starts the session | `CompleteLoginHandler` |
| `RefreshSessionUseCase` | `RefreshSession`: rotates the refresh token, gives an access token | `RefreshSessionHandler` |
| `LogoutUseCase` | `Logout`: also succeeds without a session | `LogoutHandler` |
| `BackchannelLogoutUseCase` | `BackchannelLogout`: Keycloak ended a session | `BackchannelLogoutHandler` |
| `RevokeSessionUseCase` | `RevokeSession`: signs out another browser | `RevokeSessionHandler` |
| `CreateWorkspaceUseCase` | `CreateWorkspace`: the creator becomes its owner | `CreateWorkspaceHandler` |
| `RenameWorkspaceUseCase` | `RenameWorkspace` | `RenameWorkspaceHandler` |
| `DeleteWorkspaceUseCase` | `DeleteWorkspace` | `DeleteWorkspaceHandler` |
| `RestoreWorkspaceUseCase` | `RestoreWorkspace`: within the restore window | `RestoreWorkspaceHandler` |
| `SetLegalHoldUseCase` | `SetLegalHold`: sets or lifts it | `SetLegalHoldHandler` |
| `ChangeMemberRoleUseCase` | `ChangeMemberRole` | `ChangeMemberRoleHandler` |
| `RemoveWorkspaceMemberUseCase` | `RemoveWorkspaceMember`: also for leaving | `RemoveWorkspaceMemberHandler` |
| `InviteMembersUseCase` | `InviteMembers` with `emails`, `role` | `InviteMembersHandler` |
| `RevokeInvitationUseCase` | `RevokeInvitation` | `RevokeInvitationHandler` |
| `UpdateProfileUseCase` | `UpdateProfile`: what is null stays as it is | `UpdateProfileHandler` |
| `QueryWorkspaces` | `listMine`, `listDeleted`, `listAuditEntries` | `QueryWorkspacesHandler` |
| `QueryMembers` | `listMembers` | `QueryMembersHandler` |
| `QueryInvitations` | `list` | `QueryInvitationsHandler` |
| `QueryUsers` | `me`, `findUsers(ids)` | `QueryUsersHandler` |
| `QuerySessions` | `listSessions` | `QuerySessionsHandler` |
| `IssueServiceToken` | `issue(clientId, secret)`, `publicKeys` | `IssueServiceTokenHandler` |
| `QueryWorkspaceDirectory` | Backs the `WorkspaceDirectory` module API | `QueryWorkspaceDirectoryHandler` |
| `RetainWorkspaces` | Backs the `WorkspaceRetention` module API, which the Worker doc defines | `RetainWorkspacesHandler` |
| `RecordAuditUseCase` | `RecordAudit`: backs the `AuditApi` module API, which the Worker doc defines | `RecordAuditHandler` |

Results follow the shared contracts: commands return `Either<AuthFailure, Void>`, and use cases that return data return `Either<AuthFailure, T>`. `AuthFailure` is in `port/in`; the application layer maps `AuthError` to it. `QueryWorkspaceDirectory` returns plain values, because its module API does.

What changes something takes a command, as in the shared contracts. The commands only check that what is required is there; lengths, formats and known time zones are rules of the domain. So blank fields are reported first, and the rest once nothing is blank.

- A missing cookie, code or token is not a bad request: `RefreshSession`, `CompleteLogin` and `BackchannelLogout` refuse it, and the controllers answer with `SESSION_INVALID`, `LOGIN_EXPIRED` and `INVALID_LOGOUT_TOKEN`. `StartLogin` and `Logout` work without a cookie, so they check nothing.
- Commands with a token, code or cookie show none of it in `toString`, because commands may be logged.
- `InviteMembers` validates every email before it writes, so one response lists all invalid ones.
- `PendingInvitations.acceptFor` runs at every sign-in, because an email address can change later. It skips expired and revoked invitations instead of returning `Left`, so sign-in never fails on an old invitation.
- `RefreshSessionHandler` deletes the session and returns `Left(SessionRevoked)` when a retired token is reused. That deletion must survive the `Left`. It does, because sessions live in Redis, outside the database transaction. Keep Redis transaction support off for `RedisSessionRecords`.

### Outbound ports and adapters

| Port | Kind | Adapter |
| --- | --- | --- |
| `UserRecords`, `WorkspaceRecords`, `MembershipRecords`, `InvitationRecords` | Secondary port: plain records, behind the domain repositories that the application layer implements (`StoredUserRepository` and so on) | `adapter.out.persistence` (JPA + MapStruct) |
| `SessionRecords` | Secondary port, the same for `SessionRepository` | `adapter.out.redis` (hash + refresh-token keys) |
| `MemberQueries`, `AuditQueries` | Query port | `adapter.out.persistence` (`JdbcClient`) |
| `AuditLog` | Secondary port | `adapter.out.persistence` |
| `IdentityProvider` | Secondary port: authorize URL, code exchange, ID-token validation, Keycloak refresh, logout-token validation | `adapter.out.keycloak` (Nimbus OAuth SDK) |
| `LoginStateStore` | Secondary port | `adapter.out.redis` |
| `TokenSigner` | Secondary port: sign access and service tokens, expose JWK set | `adapter.out.jwt` (Nimbus JOSE, ES256) |
| `SecretCipher` | Secondary port | `adapter.out.crypto` (AES-GCM) |
| `IntegrationEventPublisher` | Secondary port | `adapter.out.events` (Spring `ApplicationEventPublisher`) |
| `Clock`, `IdGenerator` | Shared kernel | `shared` |

Inbound adapters: `adapter.in.web` (REST controllers for the endpoints below), `adapter.in.api` (`WorkspaceDirectory` implementation delegating to `QueryWorkspaceDirectory`).

## REST API

Full request and response schemas live in `contracts/openapi/auth.yaml`. All endpoints need an access token unless marked public.

### Sign-in and tokens

| Method and path | Access | Behaviour |
| --- | --- | --- |
| `GET /api/v1/auth/login?returnTo=` | Public | Starts OIDC: stores `state`, `nonce` and PKCE verifier in `auth:login:{state}` (10 min), sets the login cookie, redirects to Keycloak. `returnTo` must be a same-origin path. |
| `GET /api/v1/auth/callback?code=&state=` | Public | Exchanges the code, validates the ID token, provisions the user, creates the session, sets the refresh cookie, redirects to `returnTo`. A person is looking at this response, so errors are a small HTML page with the `code` and a link to try again. |
| `POST /api/v1/auth/refresh` | Refresh cookie | Rotates the refresh token, returns `{ accessToken, expiresAt, user }`. |
| `POST /api/v1/auth/logout` | Refresh cookie | Deletes the session, clears the cookie, returns `{ endSessionUrl }` for Keycloak logout. |
| `POST /api/v1/auth/backchannel-logout` | Keycloak logout token | Deletes every session with the given Keycloak `sid`. |
| `POST /api/v1/auth/token` | Client credentials (basic auth) | Returns a service token for canvas sync. |
| `GET /api/v1/auth/.well-known/jwks.json` | Public | Current and previous public keys. |
| `GET /api/v1/auth/sessions` | User | The caller’s sessions. |
| `DELETE /api/v1/auth/sessions/{sessionId}` | User (own) | Signs out one session, and ends its Keycloak session. Otherwise that browser would sign in again without asking for a password. When Keycloak does not answer: 503, and the session stays, so that the user can try again. |

### Users

| Method and path | Access | Behaviour |
| --- | --- | --- |
| `GET /api/v1/users/me` | User | Profile plus workspaces and roles. |
| `PATCH /api/v1/users/me` | User | Update `displayName`, `avatarAssetId`, `timezone`. Email syncs from Keycloak on every sign-in and cannot be edited here; display name comes from Keycloak on first sign-in only. |
| `GET /api/v1/users?ids=` | User | Batch lookup, max 200 ids. Returns only users who share a workspace with the caller. |

### Workspaces

| Method and path | Access | Behaviour |
| --- | --- | --- |
| `GET /api/v1/workspaces` | User | Workspaces the caller belongs to. |
| `POST /api/v1/workspaces` | User | Creates a workspace; caller becomes `OWNER`. Any signed-in user may do this (decided 25 Dec 2026). Body: `name`, `slug`. |
| `PATCH /api/v1/workspaces/{id}` | Owner, admin | Rename. |
| `DELETE /api/v1/workspaces/{id}` | Owner | Soft-deletes; purged after 30 days. Refused with 409 `LEGAL_HOLD` under legal hold. One owner is enough. |
| `GET /api/v1/workspaces/deleted` | User | The deleted workspaces that the caller owns and can still restore: `id`, `name`, `slug`, `deletedAt`, `deletedBy` (a name), `restorableUntil`. |
| `POST /api/v1/workspaces/{id}/restore` | Owner | Brings it back. 404 for others, and after 30 days, also when it is not erased yet. |
| `GET /api/v1/workspaces/{id}/members?query=&cursor=` | Member | Members with role; `query` matches name or email prefix. |
| `POST /api/v1/workspaces/{id}/invitations` | Owner, admin | Body `{ emails[], role }`. At most 100. Users with that verified email are added at once; others get a pending invitation, accepted when they sign in with a matching verified email. Inviting someone again renews the invitation. Returns who was added and who was invited. No email is sent in v1. |
| `GET /api/v1/workspaces/{id}/invitations` | Owner, admin | Pending invitations. |
| `DELETE /api/v1/workspaces/{id}/invitations/{invitationId}` | Owner, admin | Revokes. |
| `PATCH /api/v1/workspaces/{id}/members/{userId}` | Owner, admin | Change role. Only an owner can grant or remove `OWNER`; the last owner cannot be demoted. |
| `DELETE /api/v1/workspaces/{id}/members/{userId}` | Owner, admin, or self | Removes a member. The last owner cannot leave. |
| `PUT /api/v1/workspaces/{id}/legal-hold` | Owner | Body `{ enabled, reason }`. |
| `GET /api/v1/workspaces/{id}/audit?action=&cursor=` | Owner, admin | Audit log entries, newest first. `action` keeps one kind, such as `ROLE_CHANGED`. |

## Data model

Schema `auth`. Migrations in `db/migration/auth/`. Join tables use a composite primary key instead of `id`.

```sql
create table users (
  id              uuid primary key,
  idp_issuer      text not null,
  idp_subject     text not null,
  email           citext not null unique,
  email_verified  boolean not null default false,
  display_name    text not null,
  avatar_asset_id uuid,
  timezone        text not null default 'Europe/Brussels',
  status          text not null default 'ACTIVE' check (status in ('ACTIVE','DISABLED')),
  last_login_at   timestamptz,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null,
  version         bigint not null default 0,
  unique (idp_issuer, idp_subject)
);

create table workspaces (
  id                 uuid primary key,
  name               text not null check (length(name) between 1 and 80),
  slug               text not null unique check (slug ~ '^[a-z0-9-]{3,40}$'),
  created_by         uuid not null,
  legal_hold         boolean not null default false,
  legal_hold_reason  text,
  legal_hold_set_by  uuid,
  legal_hold_set_at  timestamptz,
  deleted_at         timestamptz,
  created_at         timestamptz not null default now(),
  updated_at         timestamptz not null,
  version            bigint not null default 0
);

create table workspace_members (
  workspace_id uuid not null references workspaces(id),
  user_id      uuid not null references users(id),
  role         text not null check (role in ('OWNER','ADMIN','MEMBER','GUEST')),
  invited_by   uuid,
  joined_at    timestamptz not null default now(),
  primary key (workspace_id, user_id)
);
create index on workspace_members (user_id);

create table invitations (
  id           uuid primary key,
  workspace_id uuid not null references workspaces(id),
  email        citext not null,
  role         text not null,
  invited_by   uuid not null,
  expires_at   timestamptz not null,          -- 30 days
  accepted_at  timestamptz,
  revoked_at   timestamptz,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null
);
create unique index on invitations (workspace_id, email)
  where accepted_at is null and revoked_at is null;

create table audit_log (
  id           uuid primary key,
  workspace_id uuid not null,
  actor_id     uuid,
  action       text not null,   -- MEMBER_ADDED, MEMBER_REMOVED, ROLE_CHANGED, LEGAL_HOLD_SET, ...
  target_id    uuid,
  details      jsonb not null default '{}',
  created_at   timestamptz not null default now()
);
create index on audit_log (workspace_id, created_at desc);
```

Sessions and refresh tokens live in Redis (see shared contracts). The session hash also stores the Keycloak refresh token, encrypted with AES-GCM using `SESSION_ENCRYPTION_KEY`, and the Keycloak `sid`.

Signing keys come from the `JWT_SIGNING_KEYS` Secret (a JWK set in which one key has `"active": true`, and up to two retired ones). Rotation is an ops procedure: add a new key, mark it active, keep the old one for 24 hours.

## Events

| Event | When | Destinations |
| --- | --- | --- |
| `MemberAdded` | Member added, invitation accepted | In process; Kafka `collab.workspaces.v1` |
| `MemberRemoved` | Member removed or left | In process; Kafka; Redis `auth:access-changed` |
| `RoleChanged` | Role changed | In process; Kafka; Redis `auth:access-changed` |
| `WorkspaceDeleted` | Workspace soft-deleted | In process; Kafka; Redis `auth:access-changed` without a user |
| `WorkspaceRestored` | An owner restored it | In process |

The Redis publish runs in an `@TransactionalEventListener(phase = AFTER_COMMIT)` in `adapter.out.redis`, so it never fires for a rolled-back change. When Redis is down, Modulith’s registry keeps the event and it is sent later. Auth consumes no events.

## Security

- Realm session limits: a session cannot outlive its Keycloak session, because refresh checks it. With Keycloak’s defaults (30 minutes idle, 10 hours in total) people have to sign in again after a lunch break. Set **SSO Session Idle** and **SSO Session Max** to `SESSION_TTL`, as the dev realm does. Leave **Revoke Refresh Token** off: two tabs that refresh at the same moment may both use the same Keycloak token.
- Keycloak client: confidential, standard flow only, PKCE `S256` required, redirect URI `{COLLAB_PUBLIC_URL}/api/v1/auth/callback`, back-channel logout URL `{COLLAB_PUBLIC_URL}/api/v1/auth/backchannel-logout`. Scopes `openid profile email`.
- ID tokens are validated for issuer, audience, signature, expiry and `nonce`. A user whose Keycloak account is disabled cannot refresh (see the refresh flow).
- The refresh cookie is `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`. `POST /refresh` and `POST /logout` also require the header `X-Requested-With: collab` as a CSRF check.
- The login cookie ties a sign-in to the browser that started it: `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth`, 10 minutes, a random value whose hash is stored with the login state. Without it, someone could sign another person in to their own account by sending them a callback link. Several tabs share one cookie.
- Permission checks on workspace endpoints are made by the application services, against the database. The token may be up to 10 minutes old: with a check on the token, someone who just created a workspace could not use it yet.
- An invitation only counts for an email address that Keycloak has verified (`email_verified`). Otherwise anyone who can change their own address in Keycloak could take over an invitation. For users from a company directory, turn on **Trust Email** in Keycloak, or their invitations stay pending.
- The canvas sync client secret is stored only as an Argon2 hash in configuration.

## Key flows

### Sign-in

1. The web app finds no valid session (refresh returns 401) and navigates to `/api/v1/auth/login?returnTo=/current/path`.
2. Auth generates `state`, `nonce` and a PKCE verifier, stores them in `auth:login:{state}`, and redirects to Keycloak’s authorize endpoint.
3. The user signs in at Keycloak, which redirects to `/api/v1/auth/callback`.
4. Auth loads and deletes `auth:login:{state}` (missing, or started in another browser = 400 `LOGIN_EXPIRED`), exchanges the code, and validates the ID token.
5. Auth upserts the user by `(idp_issuer, idp_subject)` and accepts pending invitations for that verified email in one transaction, publishing `MemberAdded` for each.
6. Auth creates the session in Redis, sets the refresh cookie and redirects to `returnTo`.
7. The web app calls `POST /api/v1/auth/refresh` to get its first access token.

### Refresh

1. Auth hashes the cookie value and looks up `auth:refresh:{hash}`.
2. Not found: 401 `SESSION_INVALID`. Found, but no longer the session’s current token (reuse after rotation): delete the whole session and return 401 `SESSION_REVOKED`. The lookup key stays after rotation for this.
3. If the stored Keycloak refresh was more than 15 minutes ago, refresh against Keycloak. A Keycloak error (account disabled, session ended) deletes the session and returns 401.
4. Issue a new refresh token, retire the old one, extend the session TTL, and return a new access token with current workspace roles.

Two browser tabs may refresh at once. A retired token presented within 10 seconds of its rotation returns the same new tokens instead of revoking (grace window). For that, the session hash keeps the current refresh token encrypted, next to its hash. Every write to a session checks its `version` in a Lua script, so two instances cannot both rotate the same token.

### Sign-out

1. `POST /api/v1/auth/logout` deletes the session and refresh keys and clears the cookie.
2. The web app clears its access token and navigates to the returned Keycloak `endSessionUrl`.
3. Keycloak’s back-channel logout reaches every other app session with the same Keycloak `sid`.

### Membership change

1. An admin removes a member or changes a role; Auth updates `workspace_members`, writes `audit_log`, and publishes the event in one transaction.
2. After commit, Auth publishes `{userId, workspaceId}` on `auth:access-changed`.
3. Messaging and canvas sync re-check that user’s open connections; Messaging also removes them from every channel in that workspace when the event is `MemberRemoved`.
4. The user’s next refresh returns a token without that workspace or with the new role.

### Deleting and restoring a workspace (decided 26 Dec 2026)

1. An owner deletes the workspace. Only `deleted_at` changes: members, roles, invitations and all content stay, but nobody has access, and invitations cannot be accepted. The slug stays taken.
2. After commit, Auth publishes `{userId: null, workspaceId}` on `auth:access-changed`, and canvas sync re-checks everyone in that workspace. Messaging sends `workspace.deleted` to each member and ends their subscriptions.
3. Any owner can restore it for `RETENTION_SOFT_DELETE_DAYS`. Everything is as it was, and Messaging sends `workspace.restored`.
4. After that, the Worker erases it a part at a time, with its audit log. No record remains but a line with its id in the log of the Worker. Restoring is refused from the same moment, because it may be half erased.

## Configuration

Common variables are in the shared contracts doc. Auth adds:

| Variable | Default | Meaning |
| --- | --- | --- |
| `OIDC_ISSUER` | – | Keycloak realm URL, for example `https://sso.<company>/realms/main` |
| `OIDC_CLIENT_ID`, `OIDC_CLIENT_SECRET` | – | Keycloak client |
| `JWT_SIGNING_KEYS` | – | Path to the mounted JWK set |
| `JWT_ACCESS_TTL` | `PT10M` | Access token lifetime |
| `SESSION_TTL` | `P30D` | Sliding session lifetime |
| `SESSION_ENCRYPTION_KEY` | – | 256-bit key, base64, for the tokens stored in the session |
| `KEYCLOAK_REFRESH_INTERVAL` | `PT15M` | How often a refresh also refreshes against Keycloak |
| `SYNC_CLIENT_ID`, `SYNC_CLIENT_SECRET_HASH` | – | Canvas sync credentials |
| `INVITATION_TTL` | `P30D` | Invitation expiry |
| `RETENTION_SOFT_DELETE_DAYS` | `30` | How long a deleted workspace can be restored. The Worker erases after the same time, so give both roles the same value |

## Errors and resilience

Expected failures reach `adapter.in.web` as a `Left` and map to one problem-details `code` each:

| Error | Response |
| --- | --- |
| `InvalidRequest` | 400 `INVALID_REQUEST`, listing every invalid field |
| `LoginExpired` | 400 `LOGIN_EXPIRED` |
| `SessionInvalid`, `SessionRevoked`, `InvalidClient` | 401 `SESSION_INVALID`, `SESSION_REVOKED`, `INVALID_CLIENT` |
| `InvalidLogoutToken` | 400 `INVALID_LOGOUT_TOKEN` |
| `EmailInUse` | 409 `EMAIL_IN_USE` |
| `UserDisabled`, `NotPermitted` | 403 `USER_DISABLED`, `NOT_PERMITTED` |
| `NotFound` | 404 `NOT_FOUND` |
| `SlugTaken`, `LastOwner`, `LegalHold` | 409 `SLUG_TAKEN`, `LAST_OWNER`, `LEGAL_HOLD` |

Keycloak and Redis outages and optimistic lock conflicts stay exceptions.

| Situation | Behaviour |
| --- | --- |
| Keycloak unreachable at sign-in | Callback returns a 503 page with a retry link. |
| Keycloak unreachable at refresh | Skip the Keycloak refresh, issue app tokens anyway, retry Keycloak on the next refresh. Sessions keep working for up to 1 hour after their last successful Keycloak check; after that, refresh returns 503 and keeps the session. |
| Redis unreachable | Refresh and sign-in return 503. Existing access tokens keep working until they expire. |
| Concurrent role changes and removals | Optimistic locking on `workspaces.version`, which each of them raises; the loser gets 409 `CONFLICT`. This also keeps two owners from demoting each other at the same moment. |
| Last owner removal or demotion | 409 `LAST_OWNER`. |
| Delete under legal hold | 409 `LEGAL_HOLD`. |

HTTP calls to Keycloak use a 3-second timeout and one retry for idempotent calls (token refresh, JWKS), with a Resilience4j circuit breaker.

## Observability

- Metrics: `auth_logins_total{result}`, `auth_refresh_total{result}`, `auth_refresh_reuse_detected_total`, `auth_keycloak_request_seconds`, active sessions (gauge, sampled every 5 minutes).
- Audit: every membership, role, invitation and legal-hold change writes `audit_log`.
- Logs: sign-in, sign-out and session revocation at INFO with `userId` and `sessionId`; never tokens, codes or cookies.

## Testing

- **Unit:** token issuing and claims, refresh rotation including reuse detection and the 10-second grace window, role rules (last owner, who may grant `OWNER`), `returnTo` validation, several invalid fields reported together.
- **Rollback:** a `Left` leaves no row, no audit entry and no event; a reused refresh token still deletes the session.
- **Module:** `@ApplicationModuleTest` for `auth` with Testcontainers PostgreSQL and Redis; verify each change publishes the expected event (`Scenario` API from `spring-modulith-test`).
- **Integration:** the full sign-in flow against a Keycloak Testcontainer (`dasniko/testcontainers-keycloak`) with a test realm imported from `app/src/test/resources/keycloak/collab-test-realm.json`; back-channel logout; disabled Keycloak user fails refresh.
- **Contract:** controllers implement the generated OpenAPI interfaces; a test fails if an endpoint exists that the spec lacks.
- **Security:** requests without, with expired, and with wrong-audience tokens get 401; cross-workspace access gets 404.

## Build and deploy

- Code: `app/src/main/java/com/<company>/collab/auth/`, `in the hexagonal layout from the shared contracts doc (domain, application, adapter, config)`.
- Ships inside the `collab-app` image; runs in the `app` role only.
- Keycloak client and test realm are provisioned by `deploy/keycloak/` (realm JSON for dev, a client-only export for shared environments).

## Open questions

- [ ] Company Keycloak or our own instance? This decides who creates the client and whether back-channel logout can be enabled.
- [ ] Do guests come from the same Keycloak realm, or do we need a second identity provider for external people?
