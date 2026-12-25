-- Whether Keycloak verified the address. Set again at every sign-in.
alter table auth.users add column email_verified boolean not null default false;
