import type { ReactNode } from "react";
import { NavLink } from "react-router";

/** A page with a menu of its parts, each at its own address. */
export function TabbedPage({
  title,
  back,
  tabs,
  children,
}: {
  title: string;
  back?: ReactNode;
  tabs: { to: string; label: string }[];
  children: ReactNode;
}) {
  return (
    <div className="min-h-0 w-full flex-1 overflow-y-auto">
      <div className="mx-auto flex max-w-3xl flex-col gap-5 p-6">
        {back}
        <h1 className="text-xl font-semibold">{title}</h1>
        <nav aria-label={title} className="flex flex-wrap gap-4 border-b border-slate-200 text-sm">
          {tabs.map((it) => (
            <NavLink
              key={it.to}
              to={it.to}
              className="border-b-2 border-transparent pb-2 text-slate-600 aria-[current=page]:border-accent aria-[current=page]:font-medium aria-[current=page]:text-slate-900"
            >
              {it.label}
            </NavLink>
          ))}
        </nav>
        {children}
      </div>
    </div>
  );
}
