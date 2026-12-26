import { GenericContainer, Wait } from "testcontainers";
import type { TestProject } from "vitest/node";

declare module "vitest" {
  export interface ProvidedContext {
    redis: { host: string; port: number };
  }
}

/** One Redis for all tests. They use documents of their own, or a database of their own. */
export default async function setup(project: TestProject) {
  const redis = await new GenericContainer("redis:8.12.2")
    .withCommand(["redis-server", "--appendonly", "yes", "--appendfsync", "everysec"])
    .withExposedPorts(6379)
    .withWaitStrategy(Wait.forLogMessage(/Ready to accept connections/))
    .start();
  project.provide("redis", { host: redis.getHost(), port: redis.getMappedPort(6379) });
  return () => redis.stop();
}
