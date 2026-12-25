import { Link, Outlet } from "react-router";

export function Layout() {
  return (
    <div className="flex min-h-screen flex-col bg-white text-slate-900">
      <header className="flex items-center justify-between border-b border-slate-200 px-4 py-3">
        <Link to="/" className="font-semibold">
          Collab
        </Link>
        <Link to="/settings" className="text-sm text-slate-600 hover:text-slate-900">
          Settings
        </Link>
      </header>
      <main className="flex-1 p-6">
        <Outlet />
      </main>
    </div>
  );
}
