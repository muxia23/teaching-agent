import { m } from "motion/react";
import { useEffect, useState } from "react";

import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageScaffold, PageSplitLayout } from "@/components/app/page-scaffold";
import { SurfaceCard } from "@/components/app/surface-card";
import { Avatar } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useAuth } from "@/features/auth/auth-context";
import { nameInitials } from "@/lib/format";

type EditableField = "username" | "email";

export function AccountPage() {
  const auth = useAuth();
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [editingField, setEditingField] = useState<EditableField | null>(null);
  const avatarLabel = nameInitials(auth.user?.name ?? auth.user?.username, "TA");

  useEffect(() => {
    setUsername(auth.user?.username ?? auth.user?.name ?? "");
    setEmail(auth.user?.email ?? "");
  }, [auth.user?.email, auth.user?.name, auth.user?.username]);

  function handleToggle(field: EditableField) {
    setEditingField((currentField) => (currentField === field ? null : field));
  }

  return (
    <PageScaffold density="relaxed">
      <PageSplitLayout
        className="xl:grid-cols-[220px_minmax(0,540px)]"
        leading={
          <div className="pt-1">
            <h1 className="text-[30px] font-bold leading-none tracking-[-0.04em] text-foreground">
              Account
            </h1>
          </div>
        }
        trailing={
          <m.div
            animate="show"
            className="max-w-[540px] space-y-8"
            initial="hidden"
            variants={ewStaggerContainerVariants}
          >
            <m.div variants={ewStaggerItemVariants}>
              <SurfaceCard>
                <div className="flex items-center gap-4">
                  <Avatar label={avatarLabel} size="large" />
                  <div className="space-y-2">
                    <p className="text-2xl font-bold leading-[1.2] tracking-[-0.04em] text-foreground">
                      {auth.user?.name ?? auth.user?.username ?? "Teacher"}
                    </p>
                    <p className="text-sm leading-[1.5] text-foreground/80">
                      {auth.user?.email ?? "No email on file"}
                    </p>
                  </div>
                </div>
              </SurfaceCard>
            </m.div>

            <m.div variants={ewStaggerItemVariants}>
              <SurfaceCard>
                <div className="space-y-4">
                  <label className="block space-y-2">
                    <span className="text-sm font-medium text-foreground">Username</span>
                    <div className="ew-list-panel flex gap-3 p-3">
                      <Input
                        className="h-9 flex-1 bg-background"
                        disabled={editingField !== "username"}
                        onChange={(event) => setUsername(event.target.value)}
                        value={username}
                      />
                      <Button
                        onClick={() => handleToggle("username")}
                        size="sm"
                        type="button"
                        variant="brand"
                      >
                        Edit
                      </Button>
                    </div>
                  </label>

                  <label className="block space-y-2">
                    <span className="text-sm font-medium text-foreground">Email</span>
                    <div className="ew-list-panel flex gap-3 p-3">
                      <Input
                        className="h-9 flex-1 bg-background"
                        disabled={editingField !== "email"}
                        onChange={(event) => setEmail(event.target.value)}
                        value={email}
                      />
                      <Button
                        onClick={() => handleToggle("email")}
                        size="sm"
                        type="button"
                        variant="brand"
                      >
                        Edit
                      </Button>
                    </div>
                  </label>
                </div>
              </SurfaceCard>
            </m.div>

            <m.div className="pt-1" variants={ewStaggerItemVariants}>
              <button
                className="text-xs text-muted-foreground transition-colors hover:text-foreground hover:underline"
                onClick={() => void auth.logout()}
                type="button"
              >
                Sign out
              </button>
            </m.div>
          </m.div>
        }
      />
    </PageScaffold>
  );
}
