import { expect, test } from "vitest";
import { type AccessDecision, admit } from "../src/domain/access.js";

const open: AccessDecision = { access: "EDIT", collaborationEnabled: true, deleted: false };

test.each([
  ["an editor may write", open, { admitted: true, readOnly: false }],
  ["a viewer may only read", { ...open, access: "VIEW" }, { admitted: true, readOnly: true }],
  ["no access", { ...open, access: "NONE" }, { admitted: false, closeCode: 4403 }],
  ["a deleted document", { ...open, deleted: true }, { admitted: false, closeCode: 4404 }],
  [
    "collaboration turned off",
    { ...open, collaborationEnabled: false },
    { admitted: false, closeCode: 4409 },
  ],
] as const)("%s", (_name, decision, expected) => {
  expect(admit(decision)).toEqual(expected);
});
