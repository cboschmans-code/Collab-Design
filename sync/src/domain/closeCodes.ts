/** WebSocket close codes that clients act on. Defined in the canvas sync doc. */
export const CloseCode = {
  MessageTooBig: 1009,
  ServerRestarting: 1012,
  TryAgainLater: 1013,
  Unauthenticated: 4401,
  NoAccess: 4403,
  DocumentDeleted: 4404,
  CollaborationOff: 4409,
  IncompatibleClient: 4426,
} as const;

export type CloseCode = (typeof CloseCode)[keyof typeof CloseCode];
