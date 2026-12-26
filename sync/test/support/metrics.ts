/** What a pod shows on /metrics, for Prometheus. */
export class Metrics {
  private constructor(private readonly lines: string[]) {}

  static async of(pod: { port: number }): Promise<Metrics> {
    const answer = await fetch(`http://127.0.0.1:${pod.port}/metrics`);
    return new Metrics((await answer.text()).split("\n"));
  }

  /** Null when there is none with these labels. */
  value(name: string, ...labels: string[]): number | null {
    const line = this.find(name, labels)[0];
    return line === undefined ? null : valueOf(line);
  }

  /** The bucket that a percentile of a histogram falls in, by its upper limit. */
  percentile(name: string, percent: number): number | null {
    const buckets = this.find(`${name}_bucket`, []).map((it) => ({
      limit: Number(/le="([^"]+)"/.exec(it)?.[1]?.replace("+Inf", "Infinity")),
      count: valueOf(it),
    }));
    const all = buckets.at(-1)?.count ?? 0;
    return buckets.find((it) => it.count >= (all * percent) / 100)?.limit ?? null;
  }

  private find(name: string, labels: string[]) {
    return this.lines.filter(
      (it) => it.startsWith(`${name}{`) && labels.every((label) => it.includes(label)),
    );
  }
}

const valueOf = (line: string) =>
  Number(
    line
      .slice(line.lastIndexOf("}") + 1)
      .trim()
      .split(" ")[0],
  );
