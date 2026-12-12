import { useEffect, useMemo, useRef, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";

import { EmptyState } from "@/components/app/empty-state";
import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { useFragmentExportMutation, useProjectFragmentsQuery } from "@/features/fragments/queries";
import {
  useCreateMaterialMutation,
  useMaterialAccessLinkMutation,
  useMaterialQuery,
  useProjectMaterialsQuery,
} from "@/features/materials/queries";
import {
  useCreateParseJobMutation,
  useParseJobQuery,
  useProjectParseJobsQuery,
  useUpdateParseJobMutation,
} from "@/features/materials/parse-job-queries";
import { countLabel, formatDisplayDate, formatFileSize } from "@/lib/format";
import { getErrorMessage } from "@/services/api/api-error";
import { inferMaterialType } from "@/services/api/material-type";
import { queryKeys } from "@/services/api/query-keys";
import type {
  FragmentExportFormat,
  MaterialDetail,
  ParseJobStatus,
  ParseMode,
} from "@/services/api/types";

function getParseJobTone(status: ParseJobStatus) {
  if (status === "SUCCEEDED") {
    return "success" as const;
  }

  if (status === "RUNNING") {
    return "info" as const;
  }

  if (status === "FAILED" || status === "PARTIAL_SUCCESS" || status === "CANCELED") {
    return "danger" as const;
  }

  return "warning" as const;
}

function getParseJobLabel(status: ParseJobStatus) {
  if (status === "SUCCEEDED") {
    return "Parsed";
  }

  if (status === "RUNNING") {
    return "Parsing";
  }

  if (status === "FAILED") {
    return "Parse failed";
  }

  if (status === "PARTIAL_SUCCESS") {
    return "Partial success";
  }

  if (status === "CANCELED") {
    return "Canceled";
  }

  return "Queued";
}

function getParseModeLabel(parseMode: ParseMode) {
  if (parseMode === "STRUCTURE_FIRST") {
    return "Structure first";
  }

  if (parseMode === "OCR_ENHANCED") {
    return "OCR enhanced";
  }

  if (parseMode === "MEDIA_TRANSCRIPTION") {
    return "Media transcript";
  }

  return "Automatic";
}

function getMaterialStatusTone(parseStatus: string) {
  if (parseStatus === "PARSED") {
    return "success" as const;
  }

  if (parseStatus === "FAILED") {
    return "danger" as const;
  }

  if (parseStatus === "PARSING") {
    return "info" as const;
  }

  return "neutral" as const;
}

function displayedParseStatus(parseStatus: string, jobStatus: string | undefined) {
  if (
    jobStatus === "PENDING" ||
    jobStatus === "RUNNING"
  ) {
    return "PARSING";
  }

  return parseStatus;
}

function getMaterialStatusLabel(parseStatus: string) {
  if (parseStatus === "PARSED") {
    return "Ready to generate";
  }

  if (parseStatus === "PARSING") {
    return "Parsing";
  }

  if (parseStatus === "FAILED") {
    return "Parse failed";
  }

  if (parseStatus === "ARCHIVED") {
    return "Archived";
  }

  return "Waiting to parse";
}

function toArray<T>(value: T[] | null | undefined) {
  return Array.isArray(value) ? value : [];
}

function toStringArray(value: unknown) {
  if (!Array.isArray(value)) {
    return [] as string[];
  }

  return value.filter((item): item is string => typeof item === "string" && item.trim().length > 0);
}

function isTerminalParseJobStatus(status: ParseJobStatus) {
  return (
    status === "SUCCEEDED" ||
    status === "FAILED" ||
    status === "PARTIAL_SUCCESS" ||
    status === "CANCELED"
  );
}

export function ProjectMaterialsPage() {
  const { projectId } = useParams();
  const [searchParams] = useSearchParams();
  const courseId = searchParams.get("course");
  const queryClient = useQueryClient();
  const materialsQuery = useProjectMaterialsQuery(projectId);
  const parseJobsQuery = useProjectParseJobsQuery(projectId);
  const createMaterialMutation = useCreateMaterialMutation();
  const createParseJobMutation = useCreateParseJobMutation();
  const updateParseJobMutation = useUpdateParseJobMutation(projectId);
  const openMaterialMutation = useMaterialAccessLinkMutation();
  const exportFragmentsMutation = useFragmentExportMutation(projectId);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [uploadSuccessMessage, setUploadSuccessMessage] = useState<string | null>(null);
  const [autoQueuedMaterialIds, setAutoQueuedMaterialIds] = useState<string[]>([]);
  const [parseMode, setParseMode] = useState<ParseMode>("AUTO");
  const [enableOcr, setEnableOcr] = useState(true);
  const [preserveStructure, setPreserveStructure] = useState(true);
  const [fragmentKeyword, setFragmentKeyword] = useState("");
  const [materialFilterId, setMaterialFilterId] = useState("ALL");
  const [selectedMaterialId, setSelectedMaterialId] = useState<string | undefined>();
  const [selectedParseJobId, setSelectedParseJobId] = useState<string | undefined>();
  const [fragmentExportFormat, setFragmentExportFormat] = useState<FragmentExportFormat>("json");
  const [fragmentExportResult, setFragmentExportResult] = useState<string | null>(null);
  const refreshedTerminalParseJobsRef = useRef<Set<string>>(new Set());
  const detectedFileType = selectedFile
    ? inferMaterialType({
        fileName: selectedFile.name,
        mimeType: selectedFile.type,
      })
    : undefined;
  const rawMaterialItems = toArray(materialsQuery.data?.items);
  const materialItems = useMemo<MaterialDetail[]>(() => {
    const queuedIds = new Set(autoQueuedMaterialIds);
    return rawMaterialItems.map((item) =>
      queuedIds.has(item.id) && item.parseStatus === "UPLOADED"
        ? { ...item, parseStatus: "PARSING" as const }
        : item,
    ).sort((left, right) =>
      right.updatedAt.localeCompare(left.updatedAt),
    );
  }, [autoQueuedMaterialIds, rawMaterialItems]);
  const parseableMaterials = materialItems.filter(
    (item) => item.parseStatus === "UPLOADED" || item.parseStatus === "FAILED",
  );
  const parsedMaterials = materialItems.filter((item) => item.parseStatus === "PARSED");
  const fragmentsQuery = useProjectFragmentsQuery(projectId, {
    pageSize: 12,
    sortDirection: "DESC",
    keyword: fragmentKeyword || undefined,
    materialId: materialFilterId !== "ALL" ? materialFilterId : undefined,
  });
  const fragmentItems = toArray(fragmentsQuery.data?.items);
  const fragmentMaterialCount = new Set(fragmentItems.map((item) => item.materialId)).size;
  const fragmentTotal = fragmentsQuery.data?.pageInfo.total ?? 0;
  const parseJobItems = useMemo(() => {
    return toArray(parseJobsQuery.data?.items).sort(
      (left, right) => right.createdAt.localeCompare(left.createdAt),
    );
  }, [parseJobsQuery.data?.items]);
  const selectedMaterialQuery = useMaterialQuery(selectedMaterialId);
  const selectedParseJobQuery = useParseJobQuery(selectedParseJobId);
  const selectedMaterialSummary: MaterialDetail | null =
    materialItems.find((item) => item.id === selectedMaterialId) ?? null;
  const selectedMaterialDetail: MaterialDetail | null =
    selectedMaterialQuery.data ?? selectedMaterialSummary;
  const selectedMaterial = selectedMaterialDetail ?? selectedMaterialSummary;
  // The list refreshes while parsing runs; the cached detail does not, so the badge follows the list.
  const selectedMaterialStatus = selectedMaterial
    ? displayedParseStatus(
        selectedMaterialSummary?.parseStatus ?? selectedMaterial.parseStatus,
        parseJobItems.find(
          (job) => job.id === (selectedMaterialSummary?.latestParseJobId ?? selectedMaterial.latestParseJobId),
        )?.status,
      )
    : null;
  const selectedParseJob =
    selectedParseJobQuery.data ??
    parseJobItems.find((item) => item.id === selectedParseJobId) ??
    null;
  const selectedParseJobMaterialIds = toStringArray(selectedParseJob?.materialIds);
  const selectedMaterialTags = toStringArray(selectedMaterial?.tags);
  const selectedMaterialFragments = useMemo(
    () =>
      selectedMaterialId
        ? fragmentItems.filter((fragment) => fragment.materialId === selectedMaterialId)
        : [],
    [fragmentItems, selectedMaterialId],
  );
  const selectedParseJobMaterials = useMemo(
    () =>
      selectedParseJob
        ? materialItems.filter((item) => selectedParseJobMaterialIds.includes(item.id))
        : [],
    [materialItems, selectedParseJob, selectedParseJobMaterialIds],
  );
  useEffect(() => {
    if (!selectedMaterialId || !materialItems.some((item) => item.id === selectedMaterialId)) {
      setSelectedMaterialId(materialItems[0]?.id);
    }
  }, [materialItems, selectedMaterialId]);

  useEffect(() => {
    setAutoQueuedMaterialIds((current) => {
      if (current.length === 0) {
        return current;
      }
      const next = current.filter((materialId) => {
        const material = materialItems.find((item) => item.id === materialId);
        return material?.parseStatus === "UPLOADED";
      });
      return next.length === current.length ? current : next;
    });
  }, [materialItems]);

  useEffect(() => {
    if (!projectId) {
      return;
    }

    const newlyTerminalJobs = parseJobItems.filter((job) => {
      const refreshKey = `${job.id}:${job.status}:${job.resultSummary?.totalFragments ?? 0}`;
      return (
        isTerminalParseJobStatus(job.status) &&
        !refreshedTerminalParseJobsRef.current.has(refreshKey)
      );
    });

    if (newlyTerminalJobs.length === 0) {
      return;
    }

    newlyTerminalJobs.forEach((job) => {
      const refreshKey = `${job.id}:${job.status}:${job.resultSummary?.totalFragments ?? 0}`;
      refreshedTerminalParseJobsRef.current.add(refreshKey);
    });

    void queryClient.invalidateQueries({ queryKey: queryKeys.materials(projectId) });
    void queryClient.invalidateQueries({ queryKey: ["projects", projectId, "fragments"] });
    void queryClient.invalidateQueries({ queryKey: queryKeys.project(projectId) });
    void queryClient.invalidateQueries({ queryKey: queryKeys.knowledgeBase(projectId) });
  }, [parseJobItems, projectId, queryClient]);

  useEffect(() => {
    if (!selectedParseJobId || !parseJobItems.some((item) => item.id === selectedParseJobId)) {
      setSelectedParseJobId(parseJobItems[0]?.id);
    }
  }, [parseJobItems, selectedParseJobId]);

  async function handleUploadSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const formElement = event.currentTarget;

    if (!projectId || !selectedFile || !detectedFileType) {
      return;
    }

    setUploadSuccessMessage(null);
    const createdMaterial = await createMaterialMutation.mutateAsync({
      projectId,
      file: selectedFile,
      title,
      description,
      language: "en",
    });
    setSelectedMaterialId(createdMaterial.id);
    setAutoQueuedMaterialIds((current) => Array.from(new Set([...current, createdMaterial.id])));

    const parseJob = await createParseJobMutation.mutateAsync({
      projectId,
      materialIds: [createdMaterial.id],
      parseMode,
      options: {
        enableOcr,
        enableTranscription: false,
        preserveStructure,
      },
    });
    setSelectedParseJobId(parseJob.id);
    setUploadSuccessMessage("Uploaded. The material is queued for parsing and the status will refresh.");

    setSelectedFile(null);
    setTitle("");
    setDescription("");
    formElement.reset();
  }

  async function handleCreateParseJob() {
    if (!projectId || parseableMaterials.length === 0) {
      return;
    }

    await createParseJobMutation.mutateAsync({
      projectId,
      materialIds: parseableMaterials.map((item) => item.id),
      parseMode,
      options: {
        enableOcr,
        enableTranscription: false,
        preserveStructure,
      },
    });
  }

  async function handleCancelParseJob(parseJobId: string) {
    await updateParseJobMutation.mutateAsync({
      parseJobId,
      data: {
        desiredStatus: "CANCELED",
      },
    });
  }

  async function handleOpenMaterial(materialId: string) {
    const accessLink = await openMaterialMutation.mutateAsync(materialId);
    window.open(accessLink.url, "_blank", "noopener,noreferrer");
  }

  async function handleExportFragments() {
    if (!projectId) {
      return;
    }

    setFragmentExportResult(null);
    const result = await exportFragmentsMutation.mutateAsync({
      format: fragmentExportFormat,
      materialIds: materialFilterId !== "ALL" ? [materialFilterId] : undefined,
      fragmentIds: fragmentItems.map((item) => item.id),
      fileName: `${projectId}-fragments`,
      includeMetadata: true,
    });
    setFragmentExportResult(result.content);
  }

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader
          action={
            <Button asChild size="sm" variant="outline">
              {courseId ? (
                <Link to={`/courses/${encodeURIComponent(courseId)}`}>Back to course</Link>
              ) : (
                <Link to={`/projects/${projectId}`}>Back to workspace</Link>
              )}
            </Button>
          }
          title={courseId ? "Course materials" : "Materials"}
        />

        <div className="grid gap-5 xl:grid-cols-[320px_minmax(0,1fr)]">
          <div className="space-y-4">
            <SurfaceCard title="Upload materials">
              <form className="space-y-4" onSubmit={handleUploadSubmit}>
                <label className="space-y-2">
                  <span className="text-sm font-medium">Material title</span>
                  <Input
                    onChange={(event) => {
                      setTitle(event.target.value);
                      setUploadSuccessMessage(null);
                    }}
                    placeholder="For example: textbook notes, a worked example, a reference lesson plan"
                    value={title}
                  />
                </label>

                <div className="space-y-2">
                  <span className="text-sm font-medium">Choose a file</span>
                  <div className="flex items-center gap-3">
                    <input
                      accept=".pdf,.doc,.docx,.ppt,.pptx,image/*"
                      className="sr-only"
                      id="material-file"
                      onChange={(event) => {
                        setSelectedFile(event.target.files?.[0] ?? null);
                        setUploadSuccessMessage(null);
                      }}
                      type="file"
                    />
                    <Button
                      onClick={() => document.getElementById("material-file")?.click()}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Browse
                    </Button>
                    <span className="min-w-0 truncate text-sm text-muted-foreground">
                      {selectedFile ? selectedFile.name : "No file chosen"}
                    </span>
                  </div>
                </div>

                <label className="space-y-2">
                  <span className="text-sm font-medium">Notes</span>
                  <Textarea
                    className="min-h-24"
                    onChange={(event) => {
                      setDescription(event.target.value);
                      setUploadSuccessMessage(null);
                    }}
                    placeholder="Add how this material should be used, or what to focus on."
                    value={description}
                  />
                </label>

                <div className="ew-soft-strip">
                  {selectedFile
                    ? `Ready to upload: ${selectedFile.name}${detectedFileType ? ` · detected as ${detectedFileType}` : " · file type not recognized"}`
                    : "PDF, DOCX, PPTX, and images are supported."}
                </div>

                {selectedFile && !detectedFileType ? (
                  <p className="text-sm text-muted-foreground">
                    This file type is not recognized. Choose a supported format before uploading.
                  </p>
                ) : null}

                {createMaterialMutation.isError ? (
                  <FeedbackBlock
                    description={getErrorMessage(createMaterialMutation.error)}
                    title="Upload failed"
                    tone="error"
                  />
                ) : null}

                {uploadSuccessMessage ? (
                  <div className="ew-note-panel">{uploadSuccessMessage}</div>
                ) : null}

                <Button
                  className="w-full"
                  disabled={!selectedFile || !detectedFileType || createMaterialMutation.isPending}
                  size="sm"
                  type="submit"
                  variant="brand"
                >
                  {createMaterialMutation.isPending ? "Uploading..." : "Upload materials"}
                </Button>
              </form>
            </SurfaceCard>

            <SurfaceCard title="Parse settings">
              <div className="space-y-4">
                <label className="space-y-2">
                  <span className="text-sm font-medium">Parse mode</span>
                  <Select
                    onChange={(event) => setParseMode(event.target.value as ParseMode)}
                    value={parseMode}
                  >
                    <option value="AUTO">Automatic</option>
                    <option value="STRUCTURE_FIRST">Structure first</option>
                    <option value="OCR_ENHANCED">OCR enhanced</option>
                  </Select>
                </label>

                <div className="ew-soft-block space-y-2 text-sm text-muted-foreground">
                  <label className="flex items-center gap-3">
                    <Checkbox
                      checked={enableOcr}
                      onCheckedChange={(checked) => setEnableOcr(checked === true)}
                    />
                    <span>Enable OCR</span>
                  </label>
                  <label className="flex items-center gap-3">
                    <Checkbox
                      checked={preserveStructure}
                      onCheckedChange={(checked) => setPreserveStructure(checked === true)}
                    />
                    <span>Keep structure</span>
                  </label>
                </div>

                <div className="ew-soft-strip">
                  {`${materialItems.length} uploaded · ${parseableMaterials.length} waiting to parse · ${parsedMaterials.length} ready`}
                </div>

                {createParseJobMutation.isError ? (
                  <FeedbackBlock
                    description={getErrorMessage(createParseJobMutation.error)}
                    title="Could not start parsing"
                    tone="error"
                  />
                ) : null}

                {createParseJobMutation.isSuccess ? (
                  <div className="ew-note-panel">
                    The parse job is queued. Material status and passages refresh automatically.
                  </div>
                ) : null}

                <Button
                  className="w-full"
                  disabled={parseableMaterials.length === 0 || createParseJobMutation.isPending}
                  onClick={() => void handleCreateParseJob()}
                  size="sm"
                  type="button"
                  variant="brand"
                >
                  {createParseJobMutation.isPending
                    ? "Starting parse..."
                    : parseableMaterials.length > 0
                      ? "Parse materials waiting"
                      : "Nothing waiting to parse"}
                </Button>
              </div>
            </SurfaceCard>
          </div>

          <div className="space-y-4">
            <SurfaceCard title={courseId ? "Files" : "Lesson materials"}>
              <div className="ew-soft-strip">
                {`${countLabel(materialItems.length, "material")} · ${countLabel(fragmentTotal, "passage")} · across ${countLabel(fragmentMaterialCount, "material")}`}
              </div>

              {materialsQuery.isLoading ? <LoadingBlock label="Loading materials..." /> : null}
              {materialsQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(materialsQuery.error)}
                  title="Could not load materials"
                  tone="error"
                />
              ) : null}
              {openMaterialMutation.isError ? (
                <div className="mt-4">
                  <FeedbackBlock
                    description={getErrorMessage(openMaterialMutation.error)}
                    title="Could not open the original file"
                    tone="error"
                  />
                </div>
              ) : null}

              <div className="mt-4 space-y-3">
                {materialItems.map((item) => {
                  const latestParseJobId =
                    "latestParseJobId" in item && typeof item.latestParseJobId === "string"
                      ? item.latestParseJobId
                      : undefined;
                  const latestJob = parseJobItems.find((job) => job.id === latestParseJobId);
                  const shownStatus = displayedParseStatus(item.parseStatus, latestJob?.status);

                  return (
                    <div
                      key={item.id}
                      className={
                        selectedMaterialId === item.id ? "ew-selected-panel" : "ew-list-panel"
                      }
                    >
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                        <div className="space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <h3 className="text-sm font-medium tracking-tight">{item.title}</h3>
                            <StatusBadge label={item.fileType} tone="neutral" />
                          </div>
                          <p className="text-sm text-muted-foreground">
                            {[formatFileSize(item.fileSize), item.originalFileName]
                              .filter(Boolean)
                              .join(" · ")}
                          </p>
                          <p className="text-xs text-muted-foreground">
                            Updated {formatDisplayDate(item.updatedAt)}
                            {latestParseJobId ? ` · latest parse job ${latestParseJobId}` : ""}
                          </p>
                          <p className="text-xs text-muted-foreground">
                            {getMaterialStatusLabel(shownStatus)}
                          </p>
                        </div>
                        <div className="flex flex-wrap items-center gap-2">
                          <StatusBadge
                            label={shownStatus}
                            tone={getMaterialStatusTone(shownStatus)}
                          />
                          <Button
                            onClick={() => setSelectedMaterialId(item.id)}
                            size="sm"
                            type="button"
                            variant={selectedMaterialId === item.id ? "brand" : "outline"}
                          >
                            View details
                          </Button>
                          <Button
                            onClick={() => {
                              setMaterialFilterId(item.id);
                              setFragmentKeyword("");
                              setSelectedMaterialId(item.id);
                            }}
                            size="sm"
                            type="button"
                            variant="ghost"
                          >
                            View passages
                          </Button>
                          <Button
                            disabled={openMaterialMutation.isPending}
                            onClick={() => void handleOpenMaterial(item.id)}
                            size="sm"
                            type="button"
                            variant="ghost"
                          >
                            Open original file
                          </Button>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>

              {materialsQuery.data && materialItems.length === 0 ? (
                <div className="mt-4">
                  <EmptyState
                    description="This lesson has no materials yet. Upload notes, a lesson plan, or media."
                    title="No materials"
                  />
                </div>
              ) : null}
            </SurfaceCard>

            <SurfaceCard title="Parse jobs">
              <div className="ew-soft-strip">
                {`${countLabel(parseJobItems.length, "job")} · mode ${getParseModeLabel(parseMode)}`}
              </div>

              {parseJobsQuery.isLoading ? <LoadingBlock label="Loading parse jobs..." /> : null}
              {parseJobsQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(parseJobsQuery.error)}
                  title="Could not load parse jobs"
                  tone="error"
                />
              ) : null}
              {updateParseJobMutation.isError ? (
                <div className="mt-4">
                  <FeedbackBlock
                    description={getErrorMessage(updateParseJobMutation.error)}
                    title="Could not update the parse job"
                    tone="error"
                  />
                </div>
              ) : null}

              <div className="mt-4 space-y-3">
                {parseJobItems.map((job) => {
                  const jobMaterialIds = toStringArray(job.materialIds);

                  return (
                    <div
                      key={job.id}
                      className={
                        selectedParseJobId === job.id ? "ew-selected-panel" : "ew-list-panel"
                      }
                    >
                      <div className="flex flex-col gap-3 lg:flex-row lg:items-start lg:justify-between">
                        <div className="space-y-2">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-sm font-medium tracking-tight">{job.id}</p>
                            <StatusBadge label={getParseModeLabel(job.parseMode)} tone="neutral" />
                            <StatusBadge
                              label={getParseJobLabel(job.status)}
                              tone={getParseJobTone(job.status)}
                            />
                          </div>
                          <p className="text-sm text-muted-foreground">
                            {[
                              countLabel(jobMaterialIds.length, "material"),
                              `Progress ${job.progress}%`,
                              job.stage ?? "Waiting for a stage",
                            ].join(" · ")}
                          </p>
                          <p className="text-xs text-muted-foreground">
                            Created {formatDisplayDate(job.createdAt)}
                            {job.finishedAt ? ` · finished ${formatDisplayDate(job.finishedAt)}` : ""}
                          </p>
                          {job.resultSummary ? (
                            <p className="text-xs text-muted-foreground">
                              {[
                                `${job.resultSummary.succeededMaterials ?? 0} succeeded`,
                                `${job.resultSummary.failedMaterials ?? 0} failed`,
                                countLabel(job.resultSummary.totalFragments ?? 0, "passage"),
                              ].join(" · ")}
                            </p>
                          ) : null}
                          {job.errorMessage ? (
                            <p className="text-sm text-destructive">{job.errorMessage}</p>
                          ) : null}
                        </div>

                        <div className="flex flex-wrap gap-2">
                          <Button
                            onClick={() => setSelectedParseJobId(job.id)}
                            size="sm"
                            type="button"
                            variant={selectedParseJobId === job.id ? "brand" : "outline"}
                          >
                            View details
                          </Button>
                          {jobMaterialIds[0] ? (
                            <Button
                              onClick={() => {
                                setMaterialFilterId(jobMaterialIds[0]!);
                                setSelectedMaterialId(jobMaterialIds[0]!);
                              }}
                              size="sm"
                              type="button"
                              variant="ghost"
                            >
                              View linked materials
                            </Button>
                          ) : null}
                          {job.status === "PENDING" || job.status === "RUNNING" ? (
                            <Button
                              disabled={updateParseJobMutation.isPending}
                              onClick={() => void handleCancelParseJob(job.id)}
                              size="sm"
                              type="button"
                              variant="outline"
                            >
                              Cancel job
                            </Button>
                          ) : null}
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>

              {parseJobsQuery.data && parseJobItems.length === 0 ? (
                <div className="mt-4">
                  <EmptyState
                    description="This lesson has no parse jobs yet. Upload materials, then start parsing."
                    title="No parse jobs"
                  />
                </div>
              ) : null}
            </SurfaceCard>

            <SurfaceCard title="Material details">
              {selectedMaterialQuery.isLoading && selectedMaterialId ? (
                <LoadingBlock label="Loading material details..." />
              ) : null}
              {selectedMaterialQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(selectedMaterialQuery.error)}
                  title="Could not load material details"
                  tone="error"
                />
              ) : null}

              {selectedMaterial ? (
                <div className="space-y-4">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge label={selectedMaterial.fileType} tone="neutral" />
                    <StatusBadge
                      label={selectedMaterialStatus ?? selectedMaterial.parseStatus}
                      tone={getMaterialStatusTone(selectedMaterialStatus ?? selectedMaterial.parseStatus)}
                    />
                  </div>

                  <div>
                    <h3 className="text-base font-medium tracking-tight">
                      {selectedMaterial.title}
                    </h3>
                    <p className="mt-1 text-sm text-muted-foreground">
                      {[
                        selectedMaterial.originalFileName,
                        formatFileSize(selectedMaterial.fileSize),
                        selectedMaterial.versionLabel,
                      ]
                        .filter(Boolean)
                        .join(" · ")}
                    </p>
                  </div>

                  {selectedMaterialDetail?.description ? (
                    <div className="ew-note-panel">{selectedMaterialDetail.description}</div>
                  ) : null}

                  <div className="grid gap-3 md:grid-cols-2">
                    <div className="ew-detail-panel text-sm text-muted-foreground">
                      <p>Created {formatDisplayDate(selectedMaterial.createdAt)}</p>
                      <p className="mt-1">Updated {formatDisplayDate(selectedMaterial.updatedAt)}</p>
                      {selectedMaterialDetail?.latestParsedAt ? (
                        <p className="mt-1">
                          Parsed {formatDisplayDate(selectedMaterialDetail.latestParsedAt)}
                        </p>
                      ) : null}
                      {selectedMaterialDetail?.latestParseJobId ? (
                        <p className="mt-1">
                          Latest parse job {selectedMaterialDetail.latestParseJobId}
                        </p>
                      ) : null}
                    </div>

                    <div className="ew-detail-panel text-sm text-muted-foreground">
                      <p>Storage: {selectedMaterial.storageProvider}</p>
                      {selectedMaterialDetail?.technicalMeta?.pageCount ? (
                        <p className="mt-1">
                          {selectedMaterialDetail.technicalMeta.pageCount} pages
                        </p>
                      ) : null}
                      {selectedMaterialDetail?.technicalMeta?.slideCount ? (
                        <p className="mt-1">
                          {selectedMaterialDetail.technicalMeta.slideCount} slides
                        </p>
                      ) : null}
                      {selectedMaterialDetail?.technicalMeta?.durationSeconds ? (
                        <p className="mt-1">
                          About{" "}
                          {Math.ceil(selectedMaterialDetail.technicalMeta.durationSeconds / 60)}{" "}
                          min
                        </p>
                      ) : null}
                      {selectedMaterialDetail?.technicalMeta?.detectedLanguage ? (
                        <p className="mt-1">
                          Language {selectedMaterialDetail.technicalMeta.detectedLanguage}
                        </p>
                      ) : null}
                    </div>
                  </div>

                  {selectedMaterialTags.length > 0 ? (
                    <div className="flex flex-wrap gap-2">
                      {selectedMaterialTags.map((tag) => (
                        <span
                          key={tag}
                          className="rounded-full bg-muted px-2.5 py-1 text-xs text-muted-foreground"
                        >
                          {tag}
                        </span>
                      ))}
                    </div>
                  ) : null}

                  <div className="ew-soft-strip">
                    {countLabel(selectedMaterialFragments.length, "passage")}{" "}
                    {selectedMaterialFragments.length === 1 ? "matches" : "match"} this filter
                    {selectedMaterialId ? ". Use the passage map below to keep looking." : "."}
                  </div>

                  <div className="flex flex-wrap gap-2">
                    <Button
                      disabled={openMaterialMutation.isPending}
                      onClick={() => void handleOpenMaterial(selectedMaterial.id)}
                      size="sm"
                      type="button"
                      variant="brand"
                    >
                      Open original file
                    </Button>
                    <Button
                      onClick={() => {
                        setMaterialFilterId(selectedMaterial.id);
                        setFragmentKeyword("");
                      }}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Only this material's passages
                    </Button>
                  </div>
                </div>
              ) : (
                <EmptyState
                  description="Select a material above to see its file details and open the original."
                  title="No material selected"
                />
              )}
            </SurfaceCard>

            <SurfaceCard title="Job details">
              {selectedParseJobQuery.isLoading && selectedParseJobId ? (
                <LoadingBlock label="Loading job details..." />
              ) : null}
              {selectedParseJobQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(selectedParseJobQuery.error)}
                  title="Could not load job details"
                  tone="error"
                />
              ) : null}

              {selectedParseJob ? (
                <div className="space-y-4">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge
                      label={getParseModeLabel(selectedParseJob.parseMode)}
                      tone="neutral"
                    />
                    <StatusBadge
                      label={getParseJobLabel(selectedParseJob.status)}
                      tone={getParseJobTone(selectedParseJob.status)}
                    />
                  </div>

                  <div>
                    <h3 className="text-base font-medium tracking-tight">{selectedParseJob.id}</h3>
                    <p className="mt-1 text-sm text-muted-foreground">
                      {[
                        countLabel(selectedParseJobMaterialIds.length, "material"),
                        `Progress ${selectedParseJob.progress}%`,
                        selectedParseJob.stage ?? "Waiting for a stage",
                      ].join(" · ")}
                    </p>
                  </div>

                  <div className="grid gap-3 md:grid-cols-2">
                    <div className="ew-detail-panel text-sm text-muted-foreground">
                      <p>Created {formatDisplayDate(selectedParseJob.createdAt)}</p>
                      {selectedParseJob.startedAt ? (
                        <p className="mt-1">
                          Started {formatDisplayDate(selectedParseJob.startedAt)}
                        </p>
                      ) : null}
                      {selectedParseJob.finishedAt ? (
                        <p className="mt-1">
                          Finished {formatDisplayDate(selectedParseJob.finishedAt)}
                        </p>
                      ) : null}
                    </div>

                    <div className="ew-detail-panel text-sm text-muted-foreground">
                      <p>{countLabel(selectedParseJobMaterials.length, "linked material", "linked materials")}</p>
                      {selectedParseJob.resultSummary?.totalFragments ? (
                        <p className="mt-1">
                          {countLabel(selectedParseJob.resultSummary.totalFragments, "passage")} created
                        </p>
                      ) : null}
                      {selectedParseJob.resultSummary?.totalCharacters ? (
                        <p className="mt-1">
                          {selectedParseJob.resultSummary.totalCharacters.toLocaleString()} characters
                        </p>
                      ) : null}
                    </div>
                  </div>

                  {selectedParseJobMaterials.length > 0 ? (
                    <div className="space-y-2">
                      {selectedParseJobMaterials.map((item) => (
                        <div key={item.id} className="ew-soft-block text-sm text-muted-foreground">
                          {item.title}
                        </div>
                      ))}
                    </div>
                  ) : null}

                  {selectedParseJob.errorMessage ? (
                    <FeedbackBlock
                      description={selectedParseJob.errorMessage}
                      title="Job error"
                      tone="error"
                    />
                  ) : null}

                  <div className="flex flex-wrap gap-2">
                    {selectedParseJobMaterialIds[0] ? (
                      <Button
                        onClick={() => {
                          setMaterialFilterId(selectedParseJobMaterialIds[0]!);
                          setSelectedMaterialId(selectedParseJobMaterialIds[0]!);
                        }}
                        size="sm"
                        type="button"
                        variant="outline"
                      >
                        View first linked material
                      </Button>
                    ) : null}
                    {(selectedParseJob.status === "PENDING" ||
                      selectedParseJob.status === "RUNNING") && (
                      <Button
                        disabled={updateParseJobMutation.isPending}
                        onClick={() => void handleCancelParseJob(selectedParseJob.id)}
                        size="sm"
                        type="button"
                        variant="outline"
                      >
                        Cancel job
                      </Button>
                    )}
                  </div>
                </div>
              ) : (
                <EmptyState
                  description="Select a parse job above to see its status and linked materials."
                  title="No job selected"
                />
              )}
            </SurfaceCard>

          </div>
        </div>

        <SurfaceCard
          action={
            <div className="flex flex-wrap items-center gap-2">
              <Select
                onChange={(event) =>
                  setFragmentExportFormat(event.target.value as FragmentExportFormat)
                }
                value={fragmentExportFormat}
              >
                <option value="json">Export JSON</option>
                <option value="txt">Export TXT</option>
              </Select>
              <Button
                disabled={fragmentItems.length === 0 || exportFragmentsMutation.isPending}
                onClick={() => void handleExportFragments()}
                size="sm"
                type="button"
                variant="outline"
              >
                {exportFragmentsMutation.isPending ? "Exporting..." : "Export passages"}
              </Button>
            </div>
          }
          title="Passage map"
        >
          <div className="ew-soft-strip mb-4">
            {`${countLabel(fragmentItems.length, "matching passage", "matching passages")} · ${countLabel(fragmentMaterialCount, "material")} · ${countLabel(fragmentTotal, "passage")} in total`}
          </div>

          {exportFragmentsMutation.isError ? (
            <div className="mb-4">
              <FeedbackBlock
                description={getErrorMessage(exportFragmentsMutation.error)}
                title="Could not export passages"
                tone="error"
              />
            </div>
          ) : null}

          {fragmentExportResult ? (
            <div className="mb-4 ew-detail-panel">
              <p className="mb-2 text-sm font-medium text-foreground">Export preview</p>
              <pre className="max-h-56 overflow-auto whitespace-pre-wrap break-all text-xs text-muted-foreground">
                {fragmentExportResult}
              </pre>
            </div>
          ) : null}

          <div className="mb-4 grid gap-3 lg:grid-cols-[220px_1fr_auto]">
            <label className="space-y-2">
              <span className="text-sm font-medium">Material filter</span>
              <Select
                onChange={(event) => setMaterialFilterId(event.target.value)}
                value={materialFilterId}
              >
                <option value="ALL">All materials</option>
                {materialItems.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.title}
                  </option>
                ))}
              </Select>
            </label>

            <label className="space-y-2">
              <span className="text-sm font-medium">Passage keyword</span>
              <Input
                onChange={(event) => setFragmentKeyword(event.target.value)}
                placeholder="Search a concept, example, or passage"
                value={fragmentKeyword}
              />
            </label>

            <div className="flex items-end">
              <Button
                onClick={() => {
                  setFragmentKeyword("");
                  setMaterialFilterId("ALL");
                }}
                size="sm"
                type="button"
                variant="outline"
              >
                Clear filters
              </Button>
            </div>
          </div>

          {fragmentsQuery.isLoading ? <LoadingBlock label="Loading passages..." /> : null}
          {fragmentsQuery.isError ? (
            <FeedbackBlock
              description={getErrorMessage(fragmentsQuery.error)}
              title="Could not load passages"
              tone="error"
            />
          ) : null}

          <div className="space-y-3">
            {fragmentItems.map((fragment) => (
              <div key={fragment.id} className="ew-list-panel">
                <div className="flex flex-wrap items-center gap-2">
                  <StatusBadge label={fragment.fragmentType} tone="neutral" />
                  {fragment.materialTitle ? (
                    <StatusBadge label={fragment.materialTitle} tone="info" />
                  ) : null}
                </div>
                <p className="mt-3 text-sm leading-6">{fragment.snippet}</p>
                <p className="mt-2 text-xs text-muted-foreground">
                  {fragment.anchor?.locationLabel ?? "Location not set"}
                </p>
              </div>
            ))}
          </div>

          {fragmentsQuery.data && fragmentItems.length === 0 ? (
            <EmptyState
              description="No passages match these filters. Widen the search or start parsing."
              title="No passages"
            />
          ) : null}
        </SurfaceCard>
      </div>
    </PageScaffold>
  );
}
