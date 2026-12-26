import { createHash } from "node:crypto";

/** Who is in which channel. The same in the database and in every process that plays people. */
export class Town {
  constructor(
    /** Makes the ids of each run different. */
    readonly run: string,
    readonly users: number,
    readonly workspaces: number,
    readonly channels: number,
  ) {}

  static readonly JOINED = 10;

  person(index: number): Person {
    const workspace = index % this.workspaces;
    const place = Math.floor(index / this.workspaces);
    const perWorkspace = this.channels / this.workspaces;
    return {
      id: this.id("user", index),
      workspace: this.id("workspace", workspace),
      // Everyone looks at one of their channels, so all are looked at.
      open: this.id("channel", (place % perWorkspace) * this.workspaces + workspace),
      everyone: this.id("everyone", workspace),
      // Half of the people have something else in front of the app.
      isReading: Math.floor(place / perWorkspace) % 2 === 0,
    };
  }

  id(kind: "user" | "workspace" | "channel" | "everyone", index: number): string {
    const hash = createHash("md5").update(`${this.run}-${kind}-${index}`).digest("hex");
    return hash.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, "$1-$2-$3-$4-$5");
  }

  /** Puts it all in the database. Making it over the API would take longer than the test. */
  sql(): string {
    const id = (kind: string, index: string) => `md5('${this.run}-${kind}-' || (${index}))::uuid`;
    const { users, workspaces, channels } = this;
    const perWorkspace = channels / workspaces;
    return `
begin;
insert into auth.users (id, idp_issuer, idp_subject, email, display_name, updated_at)
select ${id("user", "u")}, 'load', '${this.run}-' || u, '${this.run}-' || u || '@example.com',
       'Person ' || u, now()
from generate_series(0, ${users - 1}) u;
insert into auth.workspaces (id, name, slug, created_by, updated_at)
select ${id("workspace", "w")}, 'Load test ' || w, '${this.run}-' || w, ${id("user", "w")}, now()
from generate_series(0, ${workspaces - 1}) w;
insert into auth.workspace_members (workspace_id, user_id, role)
select ${id("workspace", `u % ${workspaces}`)}, ${id("user", "u")}, 'MEMBER'
from generate_series(0, ${users - 1}) u;
insert into messaging.channels
  (id, workspace_id, kind, name, visibility, created_by, updated_at)
select ${id("channel", "c")}, ${id("workspace", `c % ${workspaces}`)}, 'CHANNEL', 'channel-' || c,
       'PUBLIC', ${id("user", `c % ${workspaces}`)}, now()
from generate_series(0, ${channels - 1}) c
union all
select ${id("everyone", "w")}, ${id("workspace", "w")}, 'CHANNEL', 'everyone', 'PUBLIC',
       ${id("user", "w")}, now()
from generate_series(0, ${workspaces - 1}) w;
insert into messaging.channel_members (channel_id, user_id, workspace_id, role)
select ${id("channel", `((u / ${workspaces} + j) % ${perWorkspace}) * ${workspaces} + u % ${workspaces}`)},
       ${id("user", "u")}, ${id("workspace", `u % ${workspaces}`)}, 'MEMBER'
from generate_series(0, ${users - 1}) u,
     generate_series(0, ${Math.min(Town.JOINED, perWorkspace) - 1}) j
union all
select ${id("everyone", `u % ${workspaces}`)}, ${id("user", "u")},
       ${id("workspace", `u % ${workspaces}`)}, 'MEMBER'
from generate_series(0, ${users - 1}) u;
commit;
analyze auth.users, auth.workspace_members, messaging.channels, messaging.channel_members;
`;
  }
}

export interface Person {
  id: string;
  workspace: string;
  /** The channel on their screen. */
  open: string;
  /** The channel that everyone in the workspace is in. */
  everyone: string;
  isReading: boolean;
}
