import { expect, test } from "vitest";
import { ageOf, isAtOrBefore, isLarge, retryDelay } from "../src/domain/snapshotPolicy.js";

test("waits longer after each failure, up to 30 s", () => {
  expect([1, 2, 3, 4, 50].map(retryDelay)).toEqual([2_000, 5_000, 15_000, 30_000, 30_000]);
});

test("orders the entries of a log by time and then sequence", () => {
  expect(isAtOrBefore("5-1", "5-1")).toBe(true);
  expect(isAtOrBefore("5-9", "5-10")).toBe(true);
  expect(isAtOrBefore("5-1", "5-0")).toBe(false);
  expect(isAtOrBefore("10-0", "9-7")).toBe(false);
  expect(ageOf("1000-3", 1_500)).toBe(500);
});

test("warns from 80% of the soft limit", () => {
  expect(isLarge(8 * 1024 * 1024)).toBe(false);
  expect(isLarge(9 * 1024 * 1024)).toBe(true);
});
