import type { RouteObject } from "react-router";
import { AdminScreen } from "@/features/admin";
import { ChannelHome, ChannelScreen } from "@/features/chat";
import { SearchScreen } from "@/features/search";
import { SettingsScreen } from "@/features/settings";
import { WorkspacePicker } from "@/features/workspaces";
import { Notice } from "@/shared/ui";
import { ErrorScreen } from "./ErrorScreen";
import { Layout } from "./Layout";
import { WorkspaceLayout } from "./WorkspaceLayout";

// Notification links from the worker use these paths.
export const routes: RouteObject[] = [
  {
    element: <Layout />,
    errorElement: <ErrorScreen />,
    HydrateFallback: () => null,
    children: [
      { path: "/", element: <WorkspacePicker /> },
      {
        path: "/w/:slug",
        element: <WorkspaceLayout />,
        children: [
          { index: true, element: <ChannelHome /> },
          { path: "c/:channelId", element: <ChannelScreen /> },
          {
            // Loaded on demand: PixiJS and Yjs stay out of the first bundle.
            path: "canvas",
            lazy: async () => ({ Component: (await import("@/features/canvas")).CanvasBrowser }),
          },
          {
            path: "canvas/:documentId",
            lazy: async () => ({ Component: (await import("@/features/canvas")).CanvasEditor }),
          },
          { path: "search", element: <SearchScreen /> },
          { path: "admin/*", element: <AdminScreen /> },
        ],
      },
      { path: "/settings/*", element: <SettingsScreen /> },
      { path: "*", element: <Notice title="Page not found" /> },
    ],
  },
];
