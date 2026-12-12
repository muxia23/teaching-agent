export const apiBaseUrl = import.meta.env.VITE_API_BASE_URL?.trim() || "/api/v1";
export const apiMockToken = import.meta.env.VITE_APIFOX_TOKEN?.trim() ?? "";
export const isApifoxMock = apiBaseUrl.includes("apifoxmock.com");
export const isDemoMode =
  import.meta.env.VITE_ENABLE_DEMO_MODE === "true";
export const isGenerationCreateDisabled =
  import.meta.env.VITE_GENERATION_CREATE_DISABLED === "true";
export const generationCreateDisabledMessage =
  import.meta.env.VITE_GENERATION_CREATE_DISABLED_MESSAGE?.trim() ||
  "New generation tasks are paused. Existing results can still be opened and previewed.";
