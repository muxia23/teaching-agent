import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";
import { AppProviders } from "./providers/app-providers";
import "./styles/global.css";

const container = document.querySelector<HTMLDivElement>("#app");

if (!container) {
  throw new Error("App root element not found");
}

createRoot(container).render(
  <StrictMode>
    <AppProviders>
      <App />
    </AppProviders>
  </StrictMode>,
);
