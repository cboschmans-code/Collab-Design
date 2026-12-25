import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./app/App";
import { loadConfig } from "./app/config";
import "./index.css";

const container = document.getElementById("root");
if (!container) throw new Error("index.html has no #root element");

const config = await loadConfig();
createRoot(container).render(
  <StrictMode>
    <App config={config} />
  </StrictMode>,
);
