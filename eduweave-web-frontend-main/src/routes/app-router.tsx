import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";

import { AppShell } from "@/components/app/app-shell";
import { RequireAuth } from "@/features/auth/require-auth";
import { AccountPage } from "@/pages/account-page";
import { ExportsPage } from "@/pages/exports-page";
import { KnowledgeDetailPage } from "@/pages/knowledge-detail-page";
import { KnowledgePage } from "@/pages/knowledge-page";
import { LoginPage } from "@/pages/login-page";
import { NotFoundPage } from "@/pages/not-found-page";
import { PreferencesPage } from "@/pages/preferences-page";
import { ProjectCreatePage } from "@/pages/project-create-page";
import { ProjectMaterialsPage } from "@/pages/project-materials-page";
import { ProjectPreviewPage } from "@/pages/project-preview-page";
import { ProjectSettingsPage } from "@/pages/project-settings-page";
import { ProjectsPage } from "@/pages/projects-page";
import { ProjectVersionsPage } from "@/pages/project-versions-page";
import { ProjectWorkspacePage } from "@/pages/project-workspace-page";
import { SemesterCourseCreatePage, SemesterCoursePage, SemesterCoursesPage } from "@/pages/semester-courses-page";

export function AppRouter() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Navigate replace to="/projects" />} path="/" />
        <Route element={<Navigate replace to="/projects" />} path="/home" />
        <Route element={<Navigate replace to="/projects" />} path="/home/*" />
        <Route element={<Navigate replace to="/projects" />} path="/community" />
        <Route element={<Navigate replace to="/projects" />} path="/community/*" />
        <Route element={<LoginPage />} path="/login" />
        <Route
          element={
            <RequireAuth>
              <AppShell />
            </RequireAuth>
          }
        >
          <Route element={<SemesterCoursesPage />} path="/courses" />
          <Route element={<SemesterCourseCreatePage />} path="/courses/new" />
          <Route element={<SemesterCoursePage />} path="/courses/:courseId" />
          <Route element={<ProjectsPage />} path="/projects" />
          <Route element={<ProjectCreatePage />} path="/projects/new" />
          <Route element={<ProjectWorkspacePage />} path="/projects/:projectId" />
          <Route element={<ProjectMaterialsPage />} path="/projects/:projectId/materials" />
          <Route element={<ProjectPreviewPage />} path="/projects/:projectId/preview/ppt" />
          <Route element={<ProjectVersionsPage />} path="/projects/:projectId/versions" />
          <Route element={<ProjectSettingsPage />} path="/projects/:projectId/settings" />
          <Route element={<KnowledgePage />} path="/knowledge" />
          <Route element={<KnowledgeDetailPage />} path="/knowledge/:knowledgeId" />
          <Route element={<AccountPage />} path="/account" />
          <Route element={<PreferencesPage />} path="/preferences" />
          <Route element={<ExportsPage />} path="/exports" />
        </Route>
        <Route element={<NotFoundPage />} path="*" />
      </Routes>
    </BrowserRouter>
  );
}
