import { Button } from "@/shared/ui";

/** The next page of a list, when there is one. */
export function More({
  of: list,
}: {
  of: { hasNextPage: boolean; isFetchingNextPage: boolean; fetchNextPage: () => unknown };
}) {
  return (
    list.hasNextPage && (
      <Button
        className="self-center"
        disabled={list.isFetchingNextPage}
        onClick={() => void list.fetchNextPage()}
      >
        Show more
      </Button>
    )
  );
}
