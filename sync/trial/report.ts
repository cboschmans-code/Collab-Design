let failures = 0;

export const report = {
  title: (text: string) => console.log(`\n## ${text}\n`),
  note: (text: string) => console.log(`- note: ${text}`),
  failures: () => failures,
};

export function check(what: string, holds: boolean) {
  if (!holds) failures++;
  console.log(`- ${holds ? "yes" : "NO "}: ${what}`);
}

export function percentile(values: number[], percent: number): number {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.min(Math.floor((sorted.length * percent) / 100), sorted.length - 1)] ?? NaN;
}

/** The median, the 95th and 99th percentile, in milliseconds. */
export const spread = (values: number[]) =>
  [50, 95, 99].map((it) => percentile(values, it).toFixed(1)).join(" / ");
