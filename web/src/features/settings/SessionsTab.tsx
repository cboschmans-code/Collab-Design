import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { errorText, unwrap, useApi } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { dateTimeOf } from "@/shared/lib";
import { Button, toast } from "@/shared/ui";
import { deviceName } from "./deviceName";

const KEY = ["sessions"];

export function SessionsTab() {
  const api = useApi();
  const me = useMe();
  const queryClient = useQueryClient();
  const sessions = useQuery({
    queryKey: KEY,
    queryFn: async () => (await unwrap(api.auth.GET("/api/v1/auth/sessions"))).items,
    staleTime: 0,
  });
  const signOut = useMutation({
    mutationFn: async (ids: string[]) => {
      for (const sessionId of ids) {
        await unwrap(
          api.auth.DELETE("/api/v1/auth/sessions/{sessionId}", { params: { path: { sessionId } } }),
        );
      }
    },
    onError: (error) => toast(errorText(error)),
    onSettled: () => queryClient.invalidateQueries({ queryKey: KEY }),
  });
  const items = sessions.data ?? [];
  const others = items.filter((it) => !it.current).map((it) => it.id);

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-slate-600">
        Where you are signed in. A device that you sign out may still work for up to 10 minutes.
      </p>
      {sessions.isError && <p className="text-red-700">{errorText(sessions.error)}</p>}
      <ul aria-label="Sessions" className="divide-y divide-slate-200">
        {items.map((it) => (
          <li key={it.id} className="flex items-center justify-between gap-4 py-3 text-sm">
            <div>
              <p className="font-medium">
                {deviceName(it.userAgent)}
                {it.current && <span className="font-normal text-slate-500"> (this one)</span>}
              </p>
              <p className="text-slate-600">
                Signed in {dateTimeOf(it.createdAt, me.timezone)}, last used{" "}
                {dateTimeOf(it.lastUsedAt, me.timezone)}
              </p>
            </div>
            {!it.current && (
              <Button disabled={signOut.isPending} onClick={() => signOut.mutate([it.id])}>
                Sign out
              </Button>
            )}
          </li>
        ))}
      </ul>
      {others.length > 1 && (
        <Button
          className="self-start"
          disabled={signOut.isPending}
          onClick={() => signOut.mutate(others)}
        >
          Sign out everywhere else
        </Button>
      )}
    </div>
  );
}
