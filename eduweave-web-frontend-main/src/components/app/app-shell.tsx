import type { PropsWithChildren } from "react";
import { AnimatePresence, m } from "motion/react";
import { Link, matchPath, useLocation, useOutlet } from "react-router-dom";

import { ewPanelVariants } from "@/components/app/motion-presets";
import { Avatar } from "@/components/ui/avatar";
import { nameInitials } from "@/lib/format";
import { SegmentedTabLink, SegmentedTabs } from "@/components/ui/segmented-tabs";
import { useAuth } from "@/features/auth/auth-context";
import { PreferenceSuggestionCard } from "@/features/preferences/preference-candidate-card";
import { useProjectQuery } from "@/features/projects/queries";
import { isDemoMode, isApifoxMock } from "@/lib/env";

type NavItem = {
  label: string;
  to: string;
  end?: boolean;
};

export function AppShell({ children }: PropsWithChildren) {
  const auth = useAuth();
  const location = useLocation();
  const outlet = useOutlet();
  const projectMatch =
    matchPath("/projects/:projectId/*", location.pathname) ??
    matchPath("/projects/:projectId", location.pathname);
  const projectId =
    projectMatch?.params.projectId && projectMatch.params.projectId !== "new"
      ? projectMatch.params.projectId
      : undefined;
  const projectQuery = useProjectQuery(projectId);
  // A course library is opened as a hidden project with ?course=; it is not a lesson.
  const isCourseLibrary = new URLSearchParams(location.search).has("course");
  const projectLabel = projectId
    ? isCourseLibrary
      ? (projectQuery.data?.name ?? "Course materials")
      : `Lesson / ${projectQuery.data?.name ?? "Lesson"}`
    : "Lesson";
  const contentTransitionKey = location.pathname;
  const navItems: NavItem[] = [
    ...(!isDemoMode && !isApifoxMock ? [{ label: "Courses", to: "/courses" }] : []),
    {
      label: "Lessons",
      to: "/projects",
      end: true,
    },
    ...(projectId
      ? [
          {
            label: projectLabel,
            to: isCourseLibrary ? `/projects/${projectId}/materials${location.search}` : `/projects/${projectId}`,
          },
        ]
      : []),
    ...(!isDemoMode && !isApifoxMock ? [{ label: "My preferences", to: "/preferences" }] : []),
    // Real courses keep their shared materials on the course page; this browser-only library is a demo.
    ...(isDemoMode || isApifoxMock
      ? [
          {
            label: "Course library",
            to: "/knowledge",
          },
        ]
      : []),
  ];
  const avatarLabel = nameInitials(auth.user?.name, "TA");
  const content = children ?? outlet;

  return (
    <div className="ew-app-backdrop min-h-screen text-foreground">
      <div className="mx-auto flex w-full max-w-[1440px] flex-col gap-3 px-3 py-3">
        <header className="ew-reveal sticky top-3 z-20 flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-white/65 bg-white/78 px-3 py-2 shadow-[0_12px_28px_rgba(15,23,42,0.05)] backdrop-blur-md supports-[backdrop-filter]:bg-white/58">
          <div className="min-w-0 flex-1">
            <p className="text-base font-medium leading-6 text-foreground">Teaching Agent</p>
          </div>

          <nav aria-label="Main" className="min-w-0 max-w-full overflow-x-auto">
            <SegmentedTabs className="max-w-full flex-wrap gap-1">
              {navItems.map((item) => (
                <SegmentedTabLink end={item.end} key={item.label} label={item.label} to={item.to} />
              ))}
            </SegmentedTabs>
          </nav>

          <div className="flex min-w-0 flex-1 items-center justify-end">
            <Link aria-label="Account" className="inline-flex" to="/account">
              <Avatar label={avatarLabel} />
            </Link>
          </div>
        </header>

        <main className="ew-shell-frame min-h-[calc(100svh-92px)] overflow-hidden rounded-[10px] transition-colors duration-300">
          <AnimatePresence initial={false} mode="wait">
            <m.div
              key={contentTransitionKey}
              animate="show"
              exit="exit"
              initial="hidden"
              variants={ewPanelVariants}
            >
              {content}
            </m.div>
          </AnimatePresence>
        </main>
      </div>
      <PreferenceSuggestionCard />
    </div>
  );
}
