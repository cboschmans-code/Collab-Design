export const chatKeys = {
  all: ["chat"] as const,
  channelLists: ["chat", "channels"] as const,
  channels: (workspaceId: string) => ["chat", "channels", workspaceId] as const,
  joinable: (workspaceId: string) => ["chat", "joinable", workspaceId] as const,
  channel: (channelId: string) => ["chat", "channel", channelId] as const,
  members: (channelId: string) => ["chat", "members", channelId] as const,
  /** Everything we have of a channel's history, also what was opened around an older message. */
  history: (channelId: string) => ["chat", "messages", channelId] as const,
  messages: (channelId: string, around: string | null) =>
    ["chat", "messages", channelId, around] as const,
  replies: (rootId: string) => ["chat", "replies", rootId] as const,
  presence: (workspaceId: string) => ["chat", "presence", workspaceId] as const,
};
