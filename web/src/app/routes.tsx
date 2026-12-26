import type { RouteObject } from "react-router";
import { ChannelHome, ChannelScreen } from "@/features/chat";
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
            // Loaded on demand, like other screens that many visits do not need.
            path: "canvas",
            lazy: async () => ({ Component: (await import("@/features/canvas")).CanvasBrowser }),
          },
          {
            path: "canvas/:documentId",
            lazy: async () => {
              const { loadCanvasEditor } = await import("@/features/canvas");
              return { Component: (await loadCanvasEditor()).CanvasEditor };
            },
          },
          {
            path: "search",
            lazy: async () => ({ Component: (await import("@/features/search")).SearchScreen }),
          },
          {
            path: "admin/*",
            lazy: async () => ({ Component: (await import("@/features/admin")).AdminScreen }),
          },
        ],
      },
      {
        path: "/settings/*",
        lazy: async () => ({ Component: (await import("@/features/settings")).SettingsScreen }),
      },
      { path: "*", element: <Notice title="Page not found" /> },
    ],
  },
];
