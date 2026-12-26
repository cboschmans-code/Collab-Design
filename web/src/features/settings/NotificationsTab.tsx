import type { NotificationSettings } from "@collab/api-client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import {
  disablePush,
  enablePush,
  type PushState,
  pushState,
  useNotificationSettings,
  useSaveNotificationSettings,
} from "@/features/notifications";
import { errorText, useApi } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, Field, toast } from "@/shared/ui";

export function NotificationsTab() {
  const settings = useNotificationSettings();
  return (
    <div className="flex flex-col gap-8">
      <ThisBrowser />
      {settings.isError && <p className="text-red-700">{errorText(settings.error)}</p>}
      {settings.data && <EveryDevice saved={settings.data} />}
    </div>
  );
}

const EXPLANATIONS: Record<PushState, string> = {
  on: "You get a notification here for mentions, direct messages and replies, also when Collab is closed.",
  off: "Get a notification for mentions, direct messages and replies, also when Collab is closed.",
  blocked:
    "This browser blocks notifications of Collab. Allow them in the settings of the browser, then reload.",
  unsupported: "This browser cannot show notifications of Collab.",
};

function ThisBrowser() {
  const api = useApi();
  const queryClient = useQueryClient();
  const { data: state } = useQuery({
    queryKey: ["push-state"],
    queryFn: pushState,
    staleTime: 0, // the user can change it in the browser
  });
  const change = useMutation({
    mutationFn: async () => {
      if (state === "on") await disablePush(api);
      else await enablePush(api);
    },
    // Also an attempt that failed may have changed something.
    onSettled: () => queryClient.invalidateQueries({ queryKey: ["push-state"] }),
  });
  if (!state) return null;
  const needsInstall = state === "unsupported" && isAppleTouchDevice();
  return (
    <section className="flex flex-col items-start gap-3">
      <h2 className="font-semibold">This browser</h2>
      <p className="text-sm text-slate-600">
        {needsInstall
          ? "On an iPhone or iPad, first add Collab to your home screen: tap Share, then “Add to Home Screen”. Open it from there and come back to this page."
          : EXPLANATIONS[state]}
      </p>
      {(state === "on" || state === "off") && (
        <Button
          look={state === "on" ? "plain" : "primary"}
          disabled={change.isPending}
          onClick={() => change.mutate()}
        >
          {state === "on" ? "Turn off here" : "Turn on here"}
        </Button>
      )}
      {change.isError && (
        <p className="text-sm text-red-700">This did not work. Try again later.</p>
      )}
    </section>
  );
}

/** Safari there has notifications only for apps on the home screen. An iPad says it is a Mac. */
function isAppleTouchDevice() {
  return (
    /iPhone|iPad/.test(navigator.userAgent) ||
    (navigator.userAgent.includes("Macintosh") && navigator.maxTouchPoints > 1)
  );
}

const DEFAULT_FROM = "19:00";
const DEFAULT_TO = "08:00";

function EveryDevice({ saved }: { saved: NotificationSettings }) {
  const me = useMe();
  const save = useSaveNotificationSettings();
  const [enabled, setEnabled] = useState(saved.pushEnabled);
  const [quiet, setQuiet] = useState(!!saved.quietFrom);
  const [from, setFrom] = useState(saved.quietFrom ?? DEFAULT_FROM);
  const [to, setTo] = useState(saved.quietTo ?? DEFAULT_TO);

  function submit(event: FormEvent) {
    event.preventDefault();
    save.mutate(
      { pushEnabled: enabled, ...(quiet && { quietFrom: from, quietTo: to }) },
      { onSuccess: () => toast("Saved") },
    );
  }

  return (
    <form className="flex max-w-md flex-col items-start gap-3" onSubmit={submit}>
      <h2 className="font-semibold">All your devices</h2>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={enabled}
          onChange={(event) => setEnabled(event.target.checked)}
        />
        Send notifications to the devices where they are on
      </label>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={quiet}
          disabled={!enabled}
          onChange={(event) => setQuiet(event.target.checked)}
        />
        Quiet hours, in your time zone ({me.timezone.replaceAll("_", " ")})
      </label>
      {quiet && enabled && (
        <div className="flex gap-4 pl-6">
          <Field
            label="From"
            type="time"
            required
            value={from}
            onChange={(event) => setFrom(event.target.value)}
          />
          <Field
            label="To"
            type="time"
            required
            value={to}
            onChange={(event) => setTo(event.target.value)}
          />
        </div>
      )}
      <p className="text-xs text-slate-500">The bell in Collab always shows everything.</p>
      {save.isError && <p className="text-sm text-red-700">{errorText(save.error)}</p>}
      <Button type="submit" look="primary" disabled={save.isPending}>
        Save
      </Button>
    </form>
  );
}
