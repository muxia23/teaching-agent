import { expect, test, type Page } from "@playwright/test";

const runtimeProcess = globalThis as typeof globalThis & {
  process?: {
    env?: Record<string, string | undefined>;
  };
};
const runtimeEnv = runtimeProcess.process?.env ?? {};
const isDemoFixturesRun =
  !runtimeEnv.VITE_API_BASE_URL || runtimeEnv.VITE_ENABLE_DEMO_MODE === "true";
const realE2EUsername = runtimeEnv.EDUWEAVE_E2E_USERNAME?.trim() ?? "";
const realE2EPassword = runtimeEnv.EDUWEAVE_E2E_PASSWORD?.trim() ?? "";
const isRealFixturesRun =
  !isDemoFixturesRun && Boolean(realE2EUsername) && Boolean(realE2EPassword);

async function login(page: Page, username = "teacher01", password = "123456") {
  await page.goto("/login");
  await page.getByPlaceholder("teacher01").fill(username);
  await page.getByPlaceholder("123456").fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL(/\/projects$/);
}

function isProjectWorkspacePath(urlString: string) {
  const pathname = new URL(urlString).pathname;
  return /^\/projects\/[^/]+$/.test(pathname) && pathname !== "/projects/new";
}

test.describe("demo mode core flows", () => {
  test.skip(!isDemoFixturesRun, "This run needs demo mode fixture data.");

  test("lessons list, slides preview, versions, and course library are in English", async ({
    page,
  }) => {
    await login(page);

    await expect(page.getByRole("heading", { name: "My lessons" })).toBeVisible();
    await expect(page.getByText("Binary search trees").first()).toBeVisible();

    await page.goto("/projects/project-history-001/versions");
    await expect(page.getByRole("heading", { name: "Versions" })).toBeVisible();
    await page.getByRole("button", { name: "Make this the main version" }).first().click();
    await expect(
      page.getByText("Slides main version is now V1. Preview will show this version first."),
    ).toBeVisible();

    await page.goto("/projects/project-history-001/preview/ppt");
    await expect(page.getByRole("heading", { name: "Slides preview" })).toBeVisible();
    await expect(
      page.getByRole("heading", { name: "Binary search trees v1 slides.pptx" }),
    ).toBeVisible();
    await expect(page.locator("iframe")).toBeVisible();

    await page.goto("/knowledge");
    await expect(page.getByRole("heading", { name: "Course library" })).toBeVisible();
    await page.getByRole("link", { name: "Binary search trees" }).first().click();
    await expect(page.getByRole("heading", { name: "Binary search trees" })).toBeVisible();
    await page.getByRole("button", { name: "Link lesson" }).first().click();
    await expect(page.getByRole("button", { name: "Linked" })).toBeVisible();
  });

  test("materials page supports parse-job status and passage filtering", async ({ page }) => {
    await login(page);

    await page.goto("/projects/project-history-001/materials");
    await expect(page.getByRole("heading", { name: "Materials" })).toBeVisible();
    await expect(page.getByText("parse-history-2").first()).toBeVisible();
    await page.getByRole("button", { name: "Cancel job" }).first().click();
    await expect(page.getByText("Canceled").first()).toBeVisible();

    await page.getByRole("button", { name: "View details" }).first().click();
    await expect(page.getByRole("heading", { name: "Material details" })).toBeVisible();
    await expect(page.getByRole("heading", { name: "Textbook notes and figures" }).nth(1)).toBeVisible();
    await expect(page.getByRole("heading", { name: "Job details" })).toBeVisible();

    await page.getByLabel("Material filter").selectOption({ label: "Reference lesson plan" });
    await page.getByLabel("Passage keyword").fill("Reference lesson plan");
    await expect(page.getByText(/Passage \d+ from Reference lesson plan/).first()).toBeVisible();
  });

  test("lessons page supports search and archive", async ({ page }) => {
    await login(page);

    await page.goto("/projects");
    await expect(page.getByRole("heading", { name: "My lessons" })).toBeVisible();
    await page.getByPlaceholder("Search by lesson, subject, chapter, or tag").fill("AVL trees");
    await expect(page.getByText("AVL trees").first()).toBeVisible();
    await page.getByLabel("Select lesson AVL trees").click();
    await page.getByRole("button", { name: "Archive selected" }).click();
    await expect(page.getByText("Archived 1 lesson.")).toBeVisible();
  });

  test("lessons page supports deleting a lesson from the list", async ({ page }) => {
    await login(page);

    await page.goto("/projects");
    await page.getByPlaceholder("Search by lesson, subject, chapter, or tag").fill("AVL trees");
    await expect(page.getByText("AVL trees").first()).toBeVisible();

    page.once("dialog", (dialog) => {
      expect(dialog.message()).toContain('Delete lesson "AVL trees"');
      void dialog.accept();
    });

    await page.getByRole("button", { name: "Delete lesson AVL trees" }).click();

    await expect(page.getByText('Deleted lesson "AVL trees".')).toBeVisible();
    await expect(page.getByRole("button", { name: "Delete lesson AVL trees" })).toHaveCount(0);
  });

  test("lessons page supports deleting the selected lessons", async ({ page }) => {
    await login(page);

    await page.goto("/projects");
    await page.getByPlaceholder("Search by lesson, subject, chapter, or tag").fill("AVL trees");
    await expect(page.getByText("AVL trees").first()).toBeVisible();
    await page.getByLabel("Select all filtered lessons").click();

    page.once("dialog", (dialog) => {
      expect(dialog.message()).toContain("Delete the 1 selected lesson");
      void dialog.accept();
    });

    await page.getByRole("button", { name: "Delete selected" }).click();
    await expect(page.getByText("Deleted 1 lesson.")).toBeVisible();
    await expect(page.getByRole("button", { name: "Delete selected" })).toBeDisabled();
  });

  test("teacher can create a lesson and upload materials", async ({ page }) => {
    const lessonTitle = `Playwright lesson ${Date.now()}`;

    await login(page);
    await page.goto("/projects/new");
    await page.getByLabel("Subject").fill("Data structures");
    await page.getByLabel("Topic").fill(lessonTitle);
    await page.getByLabel("Level / year").fill("Year 2");
    await page.getByLabel("Duration").fill("90 minutes");
    await page
      .getByLabel("Teaching goals and expected outputs")
      .fill("Compare binary search tree insertion and deletion, then produce slides for class.");
    await page.getByRole("button", { name: "Create and open workspace" }).click();

    await expect.poll(() => isProjectWorkspacePath(page.url())).toBe(true);
    await expect(page.getByRole("link", { name: "Materials" })).toBeVisible();
    await page.getByRole("link", { name: "Materials" }).click();
    await page.getByLabel("Material title").fill("Class notes");
    await page.locator('input[type="file"]').setInputFiles("tests/fixtures/lesson-notes.pdf");
    await page.getByRole("button", { name: "Upload materials" }).click();
    await expect(page.getByText("Uploaded")).toBeVisible();

    await page.getByRole("link", { name: "Back to workspace" }).click();
    await page.getByRole("button", { name: "Slides", exact: true }).click();
    await page.getByRole("button", { name: "Generate", exact: true }).click();
    await expect(page.getByText("Could not start generation")).toBeVisible();
    await expect(page.getByText("Not enough balance to start a new generation task")).toBeVisible();

    await page.getByRole("link", { name: "Versions" }).click();
    await expect(page.getByRole("heading", { name: "Versions" })).toBeVisible();
  });
});

test.describe("real mode smoke flows", () => {
  test.skip(!isRealFixturesRun, "Real-mode E2E credentials are missing, or demo mode is still on.");

  test("authenticated user can complete the non-AI lesson flow", async ({ page }) => {
    const lessonTitle = `Live lesson ${Date.now()}`;
    const materialTitle = `${lessonTitle} DOCX`;

    await login(page, realE2EUsername, realE2EPassword);

    await page.goto("/projects");
    await expect(page.getByRole("heading", { name: "My lessons" })).toBeVisible();

    await page.goto("/knowledge");
    await expect(page.getByRole("heading", { name: "Course library" })).toBeVisible();

    await page.goto("/exports");
    await expect(page.getByRole("heading", { name: "Exports" })).toBeVisible();

    await page.goto("/account");
    await expect(page.getByRole("heading", { name: "Account" })).toBeVisible();

    await page.goto("/projects/new");
    await page.getByLabel("Subject").fill("Data structures");
    await page.getByLabel("Topic").fill(lessonTitle);
    await page.getByLabel("Level / year").fill("Year 2");
    await page.getByLabel("Duration").fill("90 minutes");
    await page
      .getByLabel("Teaching goals and expected outputs")
      .fill("Check lesson creation, material upload, settings, and page load against the live API.");
    await page.getByRole("button", { name: "Create and open workspace" }).click();

    await expect.poll(() => isProjectWorkspacePath(page.url())).toBe(true);
    const lessonBasePath = new URL(page.url()).pathname;

    await page.goto(`${lessonBasePath}/materials`);
    await expect(page.getByRole("heading", { name: "Materials" })).toBeVisible();
    await page.getByLabel("Material title").fill(materialTitle);
    await page
      .getByPlaceholder("Add how this material should be used, or what to focus on.")
      .fill("Upload used to check parsing against the live API.");
    await page.locator('input[type="file"]').setInputFiles("/home/flow/Zhixu/test-poi-doc-proper.docx");
    await page.getByRole("button", { name: "Upload materials" }).click();
    await expect(page.getByText(materialTitle).first()).toBeVisible({ timeout: 20_000 });
    await page.getByRole("button", { name: "Parse materials waiting" }).click();
    await expect(page.getByText("The parse job is queued")).toBeVisible({ timeout: 20_000 });
    await expect(page.getByText("0 waiting to parse · 1 ready")).toBeVisible({ timeout: 60_000 });

    await page.getByRole("button", { name: "View details" }).first().click();
    await expect(page.getByRole("heading", { name: "Material details" })).toBeVisible();

    await page.goto(`${lessonBasePath}/settings`);
    await expect(page.getByRole("heading", { name: "Lesson settings" })).toBeVisible();
    const renamedTitle = `${lessonTitle} updated`;
    await page.getByLabel("Lesson name").fill(renamedTitle);
    await page.getByRole("button", { name: "Save settings" }).click();
    await expect(page.getByText("Saved. Lesson settings are updated.")).toBeVisible();

    await page.goto("/projects");
    await page.getByPlaceholder("Search by lesson, subject, chapter, or tag").fill(renamedTitle);
    await expect(page.getByText(renamedTitle).first()).toBeVisible();

    await page.goto("/knowledge");
    const knowledgeDetailLinks = page.locator('main a[href^="/knowledge/"]');
    const knowledgeCount = await knowledgeDetailLinks.count();
    if (knowledgeCount > 0) {
      await knowledgeDetailLinks.first().click();
      await expect(page).toHaveURL(/\/knowledge\/.+$/);
      await expect(page.locator("main")).toBeVisible();
    }

    await page.goto(lessonBasePath);
    await expect(page.getByRole("heading", { name: /content/i })).toBeVisible();
    await page.getByRole("button", { name: "Slides", exact: true }).click();
    await page.getByRole("button", { name: "Generate", exact: true }).click();
    await expect(page.getByText("Generation started", { exact: true })).toBeVisible({
      timeout: 20_000,
    });

    await page.getByRole("link", { name: "Open slides preview" }).click();
    await expect(page.getByRole("heading", { name: "Slides preview", exact: true })).toBeVisible();
    await expect(page.locator("iframe")).toBeVisible({ timeout: 90_000 });

    await page.goto(`${lessonBasePath}/versions`);
    await expect(page.getByRole("heading", { name: "Versions" })).toBeVisible();
    await expect(page.getByText("Slides version")).toBeVisible({ timeout: 20_000 });
    await expect(page.getByRole("link", { name: "Open preview" })).toBeVisible();
  });
});
