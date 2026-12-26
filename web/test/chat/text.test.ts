import { expect, test } from "vitest";
import {
  decodeMentions,
  encodeMentions,
  mentionLabel,
  mentionQuery,
} from "@/features/chat/model/mentions";
import { buildRows, type Row } from "@/features/chat/model/rows";
import { slugFor } from "@/features/workspaces/slugFor";
import { dayLabel, dayOf, uuid7 } from "@/shared/lib";
import { ADA, CHANNEL, GRACE, id, message } from "./samples";

test("mentions become ids, the longest name first", () => {
  const mentions = new Map([
    ["Ada", GRACE],
    ["Ada Lovelace", ADA],
    ["C++ (x)", id(3)],
  ]);
  expect(encodeMentions("@Ada Lovelace, @Ada! @Adam @C++ (x)", mentions)).toBe(
    `<@${ADA}>, <@${GRACE}>! @Adam <@${id(3)}>`,
  );
});

test("mentions survive editing, also of people with the same name", () => {
  const text = `<@${ADA}> and <@${GRACE}> and <@${id(9)}>`;
  const names: Record<string, string> = { [ADA]: "Sam", [GRACE]: "Sam" };
  const decoded = decodeMentions(text, (it) => names[it]);
  expect(decoded.text).toMatch(/^@Sam and @Sam \(.+\) and <@/);
  expect(encodeMentions(decoded.text, decoded.mentions)).toBe(text);
  const other = { id: GRACE, displayName: "Sam", email: "sam@example.com" };
  expect(mentionLabel(other, new Map([["Sam", ADA]]))).toBe("Sam (sam@example.com)");
});

test.each([
  ["hi @gra", { start: 3, query: "gra" }],
  ["@", { start: 0, query: "" }],
  ["(@Grace Ho", { start: 1, query: "Grace Ho" }],
  ["mail ada@example.com", null],
  ["hi @ there", null],
])("the name being typed in %j", (text, expected) => {
  expect(mentionQuery(text, text.length)).toEqual(expected);
});

test("groups messages by person and day, and marks what was unread", () => {
  const at = (iso: string) => ({ createdAt: iso });
  const rows = buildRows(
    [
      message(1, at("2026-12-25T22:58:00Z")),
      message(2, at("2026-12-25T22:59:00Z")),
      message(3, at("2026-12-25T23:01:00Z")), // the next day in Brussels
      message(4, { ...at("2026-12-25T23:02:00Z"), authorId: ADA }),
      message(5, at("2026-12-25T23:03:00Z")),
      message(6, at("2026-12-25T23:04:00Z")),
      message(7, at("2026-12-25T23:20:00Z")),
    ],
    [],
    { me: ADA, timezone: "Europe/Brussels", lastRead: id(5) },
  );
  const short = (it: Row) =>
    it.type === "message" ? `${it.message.text.slice(5)}${it.continues ? "+" : ""}` : it.key;
  expect(rows.map(short)).toEqual([
    "day-2026-12-25",
    "1",
    "2+",
    "day-2026-12-26",
    "3",
    "4",
    "5",
    "unread",
    "6",
    "7",
  ]);
});

test("a pending message keeps its key when it is sent, and shows once", () => {
  const pending = {
    clientId: "c1",
    channelId: CHANNEL,
    text: "hi",
    createdAt: "2026-12-26T12:00:05.000Z",
    state: "sending" as const,
  };
  const options = { me: ADA, timezone: "UTC" };
  const before = buildRows([message(1)], [pending], options);
  const mine = message(2, { authorId: ADA, clientId: "c1" });
  const after = buildRows([message(1), mine], [pending], options);
  expect(after.map((it) => it.key)).toEqual(before.map((it) => it.key));
});

test("days, ids and addresses", () => {
  const now = new Date("2026-12-26T12:00:00Z");
  expect(dayOf("2026-12-25T23:30:00Z", "Europe/Brussels")).toBe("2026-12-26");
  expect(dayLabel("2026-12-26", "UTC", now)).toBe("Today");
  expect(dayLabel("2026-12-25", "UTC", now)).toBe("Yesterday");
  expect(uuid7(1)).toMatch(/^00000000-0001-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
  expect(uuid7(1) < uuid7(2)).toBe(true);
  expect(slugFor(" Café Zürich & Co. ")).toBe("cafe-zurich-co");
});
