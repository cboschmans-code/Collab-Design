import { ArrowLeft } from "lucide-react";
import { Link, Navigate, Route, Routes } from "react-router";
import { TabbedPage } from "@/shared/ui";
import { NotificationsTab } from "./NotificationsTab";
import { ProfileTab } from "./ProfileTab";
import { SessionsTab } from "./SessionsTab";

const TABS = [
  { to: "/settings/profile", label: "Profile" },
  { to: "/settings/notifications", label: "Notifications" },
  { to: "/settings/sessions", label: "Sessions" },
];

export function SettingsScreen() {
  return (
    <TabbedPage
      title="Settings"
      tabs={TABS}
      back={
        <Link to="/" className="flex items-center gap-1 text-sm text-accent">
          <ArrowLeft size={16} aria-hidden /> Back to your workspace
        </Link>
      }
    >
      <Routes>
        <Route path="profile" element={<ProfileTab />} />
        <Route path="notifications" element={<NotificationsTab />} />
        <Route path="sessions" element={<SessionsTab />} />
        <Route path="*" element={<Navigate to="/settings/profile" replace />} />
      </Routes>
    </TabbedPage>
  );
}
