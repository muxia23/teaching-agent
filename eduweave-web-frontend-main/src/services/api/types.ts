import type { LessonOutline } from "@/services/api/semester-course-service";

export type SuccessEnvelope<T> = {
  code: number;
  message: string;
  traceId: string;
  data: T;
};

export type Pagination = {
  page: number;
  pageSize: number;
  total: number;
  totalPages: number;
  hasNext: boolean;
};

export type PageData<T> = {
  items: T[];
  pageInfo: Pagination;
};

export type ListQuery = {
  page?: number;
  pageSize?: number;
  sortDirection?: "ASC" | "DESC";
};

export type ApiErrorPayload = {
  code: number;
  message: string;
  traceId: string;
  status: number;
  errorType: string;
  path: string;
  timestamp: string;
  suggestion?: string;
  errors?: Array<{
    field?: string;
    message?: string;
  }>;
};

export type ApifoxErrorPayload = {
  apifoxError?: {
    code?: number;
    message?: string;
  };
};

export type UserSummary = {
  id: string;
  name: string;
};

export type UserProfile = {
  id: string;
  username: string;
  name: string;
  email?: string;
  role: string;
  createdAt: string;
};

export type EmailVerificationCodeSendInput = {
  email: string;
};

export type EmailVerificationCodeSendResult = {
  email: string;
  scene: string;
  provider: string;
  expiresIn: number;
  resendCooldownSeconds: number;
};

export type UserRegisterInput = {
  email: string;
  password: string;
  name: string;
  verificationCode: string;
};

export type SessionTokenData = {
  tokenType: string;
  accessToken: string;
  expiresIn: number;
  refreshToken: string;
  refreshExpiresIn: number;
  user: UserSummary;
};

export type ProjectStatus = "DRAFT" | "ACTIVE" | "ARCHIVED";
export type ProjectAccessLevel = "OWNER" | "ADMIN" | "EDITOR" | "VIEWER";
export type ProjectVisibility = "PRIVATE" | "SHARED";
export type ProjectQueryScope = "ALL" | "MINE" | "SHARED";

export type OrganizationType = "TENANT" | "SCHOOL" | "TEACHING_GROUP" | "DEPARTMENT";
export type OrganizationMemberRole = "OWNER" | "ADMIN" | "EDITOR" | "VIEWER";

export type OrganizationSummary = {
  id: string;
  name: string;
  type: OrganizationType | string;
};

export type Organization = OrganizationSummary & {
  description?: string;
  owner: UserSummary;
  currentRole?: OrganizationMemberRole | string;
  memberCount: number;
  createdAt: string;
  updatedAt: string;
};

export type OrganizationCreateInput = {
  name: string;
  type: OrganizationType | string;
  description?: string;
};

export type OrganizationUpdateInput = Partial<OrganizationCreateInput>;

export type OrganizationMember = {
  userId: string;
  name: string;
  email?: string;
  role: OrganizationMemberRole | string;
  joinedAt: string;
  updatedAt?: string;
};

export type OrganizationMemberCreateInput = {
  email: string;
  role: OrganizationMemberRole | string;
};

export type OrganizationMemberUpdateInput = {
  role: OrganizationMemberRole | string;
};

export type Project = {
  id: string;
  name: string;
  title?: string;
  subject: string;
  gradeLevel?: string;
  stage?: string;
  semester?: string;
  chapterTitle?: string;
  description?: string;
  status: ProjectStatus;
  tags?: string[];
  ownerUserId?: string;
  owner: UserSummary;
  organizationId?: string;
  organization?: OrganizationSummary;
  visibility?: ProjectVisibility;
  accessLevel?: ProjectAccessLevel;
  metrics: {
    materialCount: number;
    parsedMaterialCount: number;
    fragmentCount: number;
    parseJobCount: number;
    generationJobCount: number;
    artifactCount: number;
    interactiveResourceCount: number;
  };
  createdAt: string;
  updatedAt: string;
};

export type ProjectCreateInput = {
  name: string;
  subject: string;
  gradeLevel?: string;
  semester?: string;
  chapterTitle?: string;
  description?: string;
  tags?: string[];
  organizationId?: string;
  visibility?: ProjectVisibility;
};

export type ProjectUpdateInput = {
  name?: string;
  subject?: string;
  gradeLevel?: string;
  semester?: string;
  chapterTitle?: string;
  description?: string;
  status?: ProjectStatus;
  tags?: string[];
  organizationId?: string;
  visibility?: ProjectVisibility;
};

export type ProjectListParams = ListQuery & {
  keyword?: string;
  status?: ProjectStatus;
  subject?: string;
  gradeLevel?: string;
  organizationId?: string;
  scope?: ProjectQueryScope;
};

export type FileType = "PDF" | "DOCX" | "PPTX" | "IMAGE" | "AUDIO" | "VIDEO";
export type MaterialUploadStatus = "PENDING" | "UPLOADING" | "UPLOADED" | "STORED" | "FAILED";
export type MaterialParseStatus = "UPLOADED" | "PARSING" | "PARSED" | "FAILED" | "ARCHIVED";

export type MaterialSummary = {
  id: string;
  projectId: string;
  uploadedBy?: string;
  materialType?: FileType | string;
  fileName?: string;
  title: string;
  originalFileName?: string;
  fileType: FileType;
  mimeType: string;
  fileSize: number;
  uploadStatus?: MaterialUploadStatus;
  language?: string;
  parseStatus: MaterialParseStatus;
  storageProvider: string;
  storageKey: string;
  storagePath?: string;
  versionLabel?: string;
  tags?: string[];
  createdAt: string;
  updatedAt: string;
};

export type MaterialDetail = MaterialSummary & {
  description?: string;
  latestParseJobId?: string;
  latestParsedAt?: string;
  technicalMeta?: {
    checksum?: string;
    pageCount?: number;
    slideCount?: number;
    durationSeconds?: number;
    detectedLanguage?: string;
  };
};

export type MaterialCreateInput = {
  projectId: string;
  file: File;
  title?: string;
  description?: string;
  language?: string;
  versionLabel?: string;
  tags?: string[];
};

export type MaterialUpdateInput = {
  title?: string;
  description?: string;
  language?: string;
  versionLabel?: string;
  tags?: string[];
};

export type MaterialListParams = ListQuery & {
  keyword?: string;
  fileType?: FileType;
  parseStatus?: MaterialParseStatus;
};

export type ParseJobStatus =
  | "PENDING"
  | "RUNNING"
  | "SUCCEEDED"
  | "FAILED"
  | "PARTIAL_SUCCESS"
  | "CANCELED";

export type ParseMode = "AUTO" | "STRUCTURE_FIRST" | "OCR_ENHANCED" | "MEDIA_TRANSCRIPTION";

export type ParseJobOptions = {
  enableOcr?: boolean;
  enableTranscription?: boolean;
  preserveStructure?: boolean;
  chunkSize?: number;
  chunkOverlap?: number;
  mockFail?: boolean;
};

export type ParseJobResultSummary = {
  totalMaterials?: number;
  succeededMaterials?: number;
  failedMaterials?: number;
  totalFragments?: number;
  totalCharacters?: number;
};

export type ParseJobSummary = {
  id: string;
  projectId: string;
  materialId?: string;
  materialIds: string[];
  jobType?: string;
  parseMode: ParseMode;
  status: ParseJobStatus;
  progress: number;
  stage?: string;
  createdBy?: string;
  createdAt: string;
  updatedAt?: string;
  startedAt?: string;
  finishedAt?: string;
  errorMessage?: string;
  resultSummaryText?: string;
  resultSummary?: ParseJobResultSummary;
};

export type ParseJobDetail = ParseJobSummary;

export type ParseJobCreateInput = {
  projectId: string;
  materialIds: string[];
  parseMode?: ParseMode;
  options?: ParseJobOptions;
};

export type ParseJobUpdateInput = {
  desiredStatus: "CANCELED";
};

export type ParseJobListParams = ListQuery & {
  status?: ParseJobStatus;
  materialId?: string;
};

export type GenerationJobStatus = "PENDING" | "RUNNING" | "SUCCEEDED" | "FAILED" | "CANCELED";
export type GenerationOutputType = "COURSEWARE" | "GAME" | "ANIMATION" | "SLIDE_DECK";
export type GenerationCitationMode = "NONE" | "APPENDIX";
export type GenerationExportFormat = "PDF" | "DOCX" | "MARKDOWN" | "HTML";
export type GenerationSourceType =
  | "PROJECT_MATERIAL"
  | "PARSE_FRAGMENT"
  | "TRANSCRIPT_SEGMENT"
  | "REFERENCE_MATERIAL"
  | "SYSTEM_TEMPLATE"
  | "COURSEWARE_MARKDOWN"
  | "COURSEWARE_DECK_JSON"
  | "GAME_HTML"
  | "ANIMATION_HTML";
export type GenerationSourceStatus = "UPLOADED" | "PROCESSING" | "PROCESSED" | "FAILED";
export type GenerationJobType = "SLIDE_DECK" | "GAME" | "ANIMATION";

export type GenerationJobSummary = {
  id: string;
  projectId: string;
  title: string;
  jobType?: GenerationJobType;
  outputType: GenerationOutputType;
  status: GenerationJobStatus;
  progress: number;
  artifactCount: number;
  resultSummary?: string;
  createdBy?: string;
  createdAt: string;
  updatedAt?: string;
  startedAt?: string;
  finishedAt?: string;
};

export type GenerationContentProfile = {
  lessonTitle?: string;
  chapterTitle?: string;
  subject?: string;
  gradeLevel?: string;
  audience?: string;
  durationMinutes?: number;
  language?: string;
  teachingObjectives?: string[];
  keyPoints?: string[];
  difficultyPoints?: string[];
  /** The teacher's saved preferences added to the prompts when the job was created. */
  teacherPreferences?: { statement: string; scope: string }[];
  /** What the teacher wrote for this lesson in the requirements box. */
  teacherRequirements?: string;
};

export type GenerationSourceSelection = {
  mode?: string;
  selectionMode?: string;
  materialIds?: string[];
  fragmentIds?: string[];
  transcriptionSessionIds?: string[];
  transcriptSegmentIds?: string[];
  keyword?: string;
  retrievalQuery?: string;
  maxFragments?: number;
  includeTranscript?: boolean;
  includeReferenceMaterial?: boolean;
  /** Lessons of a semester course search its course library unless this is false. */
  includeCourseLibrary?: boolean;
  citationMode?: GenerationCitationMode;
};

export type GenerationSelectionSummary = {
  materialIds?: string[];
  fragmentIds?: string[];
  transcriptionSessionIds?: string[];
  transcriptSegmentIds?: string[];
  includeTranscript?: boolean;
  includeReferenceMaterial?: boolean;
  keywordRecallUsed?: boolean;
  keyword?: string;
  materialCount?: number;
  fragmentCount?: number;
  transcriptCount?: number;
  totalSourceCount?: number;
  warnings?: string[];
  resolutionMode?: string;
  searchBackend?: string;
};

export type GenerationRenderOptions = {
  themeName?: string;
  pageCount?: number;
  includeCover?: boolean;
  includeAgenda?: boolean;
  includeSummary?: boolean;
  includeExercises?: boolean;
  includeInteractiveResources?: boolean;
  includeAnimations?: boolean;
  exportFormats?: GenerationExportFormat[];
};

export type GenerationJobDetail = GenerationJobSummary & {
  requestPayload?: string;
  contentProfile?: GenerationContentProfile;
  sourceSelection?: GenerationSourceSelection;
  selectionSummary?: GenerationSelectionSummary;
  renderOptions?: GenerationRenderOptions;
  errorMessage?: string;
  primaryArtifact?: PrimaryArtifact;
};

export type GenerationSourceSummary = {
  id: string;
  projectId: string;
  generationJobId: string;
  sourceType: GenerationSourceType;
  fileName: string;
  mimeType: string;
  fileSize: number;
  versionNo?: number;
  checksum?: string;
  storageProvider?: string;
  storageKey?: string;
  status?: GenerationSourceStatus;
  note?: string;
  createdBy?: string;
  createdAt: string;
  updatedAt?: string;
};

export type GenerationSourceDetail = GenerationSourceSummary;

export type GenerationSourceUploadInput = {
  generationJobId: string;
  file?: File;
  sourceType?: GenerationSourceType;
  fileName?: string;
  versionNo?: number;
  checksum?: string;
  note?: string;
  autoStartRender?: boolean;
};

export type GenerationJobCreateInput = {
  projectId: string;
  title: string;
  outputType: GenerationOutputType;
  lessonTitle: string;
  subject: string;
  chapterTitle?: string;
  gradeLevel?: string;
  audience?: string;
  durationMinutes?: number;
  language?: string;
  teachingObjectives?: string[];
  keyPoints?: string[];
  difficultyPoints?: string[];
  lessonOutline?: LessonOutline;
  lessonOutlineRevision?: number;
  teacherRequirements?: string;
  materialIds: string[];
  includeReferenceMaterial?: boolean;
  includeCourseLibrary?: boolean;
  citationMode?: GenerationCitationMode;
  themeName?: string;
  pageCount?: number;
  includeCover?: boolean;
  includeAgenda?: boolean;
  includeSummary?: boolean;
  includeExercises?: boolean;
  includeInteractiveResources?: boolean;
  includeAnimations?: boolean;
  exportFormats?: GenerationExportFormat[];
};

export type GenerationJobListParams = ListQuery & {
  status?: GenerationJobStatus;
  jobType?: GenerationJobType;
  outputType?: GenerationOutputType;
};

export type GenerationJobUpdateInput = {
  desiredStatus: "CANCELED";
};

export type ArtifactType =
  | "DOCX"
  | "PPTX"
  | "MARKDOWN"
  | "PDF"
  | "COURSEWARE_PPTX"
  | "COURSEWARE_PDF"
  | "COURSEWARE_HTML"
  | "COURSEWARE_SVG_PAGES"
  | "COURSEWARE_MARKDOWN"
  | "GAME_HTML"
  | "ANIMATION_HTML"
  | "INTERMEDIATE_FILE";
export type ArtifactStatus = "GENERATING" | "READY" | "FAILED" | "DELETED";

export type ArtifactSummary = {
  id: string;
  projectId: string;
  generationJobId: string;
  artifactType: ArtifactType;
  fileName: string;
  mimeType: string;
  fileSize: number;
  versionNo: number;
  storageProvider: string;
  storageKey: string;
  storagePath?: string;
  status?: ArtifactStatus;
  previewSupported?: boolean;
  createdAt: string;
  updatedAt?: string;
};

export type ArtifactDetail = ArtifactSummary & {
  checksum?: string;
  previewSupported?: boolean;
};

export type VersionPreferenceFamily = "COURSEWARE";

export type VersionPreference = {
  family: VersionPreferenceFamily;
  artifactId: string;
  versionNo?: number;
};

export type ArtifactListParams = ListQuery & {
  artifactType?: ArtifactType;
  generationJobId?: string;
};

export type PrimaryArtifact = {
  artifactId: string;
  artifactType: ArtifactType;
  fileName: string;
  mimeType: string;
  fileSize: number;
  status: ArtifactStatus;
  previewSupported?: boolean;
  accessLink?: AccessLink;
};

export type FragmentType =
  | "HEADING"
  | "TITLE"
  | "PARAGRAPH"
  | "SLIDE_BLOCK"
  | "OCR_BLOCK"
  | "TRANSCRIPT_SEGMENT"
  | "TABLE"
  | "LIST"
  | "OCR_TEXT"
  | "SLIDE_NOTE"
  | "AUDIO_TRANSCRIPT"
  | "VIDEO_TRANSCRIPT";

export type FragmentAnchorType =
  | "PAGE_PARAGRAPH"
  | "HEADING_PARAGRAPH"
  | "SLIDE_BLOCK"
  | "OCR_BLOCK"
  | "AUDIO_SEGMENT"
  | "VIDEO_SEGMENT";

export type FragmentAnchor = {
  anchorType: FragmentAnchorType;
  locationLabel: string;
  page?: number;
  paragraph?: number;
  heading?: string;
  slide?: number;
  block?: number;
  startMs?: number;
  endMs?: number;
};

export type FragmentSummary = {
  id: string;
  projectId: string;
  materialId: string;
  parseJobId?: string;
  sourceType?: string;
  sequenceNo?: number;
  materialTitle?: string;
  fragmentType: FragmentType;
  anchor: FragmentAnchor;
  anchorJson?: string;
  snippet: string;
  score?: number;
  createdAt: string;
  updatedAt?: string;
};

export type FragmentDetail = FragmentSummary & {
  contentText?: string;
  contentSummary?: string;
  tokenCount?: number;
  keywords?: string[];
  metadata?: {
    speaker?: string;
    ocrConfidence?: number;
    language?: string;
  };
};

export type FragmentSearchParams = ListQuery & {
  keyword?: string;
  materialId?: string;
  fragmentType?: FragmentType;
  anchorType?: FragmentAnchorType;
};

export type FragmentExportFormat = "txt" | "json";

export type FragmentExportRequest = {
  format: FragmentExportFormat;
  materialIds?: string[];
  fragmentIds?: string[];
  fileName?: string;
  includeMetadata?: boolean;
};

export type FragmentExportResult = {
  fileName: string;
  contentType: string;
  format: FragmentExportFormat;
  content: string;
  downloadUrl?: string;
  expireAt?: string;
};

export type TranscriptionSessionStatus =
  | "CREATED"
  | "CONNECTING"
  | "RUNNING"
  | "COMPLETED"
  | "FAILED"
  | "CLOSED";

export type TranscriptionAudioFormat = "PCM" | "WAV" | "OPUS";

export type TranscriptionConnectionInfo = {
  protocol: "WEBSOCKET";
  endpoint: string;
  sessionToken: string;
  expiresAt: string;
};

export type TranscriptionSessionSummary = {
  id: string;
  projectId: string;
  sourceMaterialId?: string | null;
  parseJobId?: string | null;
  title?: string;
  status: TranscriptionSessionStatus;
  language: string;
  createdAt: string;
  startedAt?: string;
  endedAt?: string;
};

export type TranscriptionSessionDetail = TranscriptionSessionSummary & {
  audioFormat?: string;
  sampleRate?: number;
  enableTimestamps?: boolean;
  enablePunctuation?: boolean;
  enableVad?: boolean;
  hotWords?: string[];
  connectionInfo?: TranscriptionConnectionInfo;
  resultSummary?: {
    segmentCount?: number;
    characterCount?: number;
  };
};

export type TranscriptSegmentSummary = {
  id: string;
  sessionId: string;
  sourceMaterialId?: string | null;
  parseJobId?: string | null;
  sequenceNo: number;
  text: string;
  isFinal?: boolean | null;
  startMs?: number;
  endMs?: number;
  confidence?: number;
  createdAt: string;
};

export type TranscriptSegmentDetail = TranscriptSegmentSummary;

export type TranscriptionSessionListParams = ListQuery & {
  status?: TranscriptionSessionStatus;
  keyword?: string;
};

export type TranscriptionSessionCreateInput = {
  projectId: string;
  title?: string;
  language: string;
  audioFormat?: TranscriptionAudioFormat;
  sampleRate?: 8000 | 16000;
  enableTimestamps?: boolean;
  enablePunctuation?: boolean;
  enableVad?: boolean;
  hotWords?: string[];
};

export type TranscriptionFromAudioInput = {
  projectId: string;
  audioStoragePath: string;
  sourceMaterialId: string;
  parseJobId?: string | null;
  language?: string | null;
};

export type UploadedAudioTranscriptionInput = {
  projectId: string;
  file: File;
  title?: string;
  language?: string;
  enableTimestamps?: boolean;
  enablePunctuation?: boolean;
};

export type UploadedAudioTranscriptionResult = {
  transcriptText: string;
  audioStoragePath: string;
  session: TranscriptionSessionDetail;
  segments: TranscriptSegmentSummary[];
};

export type RealtimeTranscriptionSessionRequest = {
  projectId: string;
  title?: string | null;
  sourceMaterialId?: string | null;
  parseJobId?: string | null;
  language?: string | null;
  enableTimestamps?: boolean | null;
  enablePunctuation?: boolean | null;
  enableVad?: boolean | null;
  hotWords?: string[] | null;
  audioFormat?: string | null;
  sampleRate?: number | null;
};

export type RealtimeTranscriptionSession = {
  sessionId: string;
  status: TranscriptionSessionStatus;
  projectId: string;
  sourceMaterialId?: string | null;
  parseJobId?: string | null;
  wsUrl: string;
  ackDestination: string;
  resultDestination: string;
  language?: string | null;
  connectionInfo?: TranscriptionConnectionInfo;
  resultSummary?: {
    segmentCount?: number;
    characterCount?: number;
  };
};

export type RealtimeTranscriptionUpdate = {
  sessionId: string;
  status: TranscriptionSessionStatus;
  message: string;
  segments: TranscriptSegmentSummary[];
  resultSummary?: {
    segmentCount?: number;
    characterCount?: number;
  };
};

export type RealtimeTranscriptionError = {
  sessionId?: string | null;
  code: string;
  message: string;
};

export type VoiceInputTranscriptionInput = {
  file: File;
  durationMs: number;
  language?: string;
  signal?: AbortSignal;
};

export type VoiceInputTranscriptionResult = {
  transcriptText: string;
  language: string;
  durationMs: number;
  audioFormat: string;
  segmentCount: number;
  provider: string;
};

export type InteractiveResourceType = "H5P_GAME" | "QUIZ" | "EMBED" | "WHITEBOARD" | "MICRO_GAME";
export type InteractiveSourcePlatform = "H5P" | "RIVE" | "EXTERNAL" | "INTERNAL";
export type InteractiveResourceStatus = "DRAFT" | "ACTIVE" | "ARCHIVED" | "DISABLED";
export type PreviewMode = "IFRAME" | "LINK" | "IMAGE" | "FILE";

export type InteractiveResourceSummary = {
  id: string;
  projectId: string;
  resourceType: InteractiveResourceType;
  title: string;
  description?: string;
  coverImageUrl?: string;
  previewUrl?: string;
  sourcePlatform: InteractiveSourcePlatform;
  status: InteractiveResourceStatus;
  tags?: string[];
  metadata?: Record<string, unknown>;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
};

export type InteractiveResourceDetail = InteractiveResourceSummary & {
  launchUrl?: string;
  previewMode?: PreviewMode;
  previewSupported?: boolean;
  previewAspectRatio?: string;
  previewTitle?: string;
  previewDescription?: string;
  embedAllowed?: boolean;
  launchInNewTab?: boolean;
};

export type InteractiveResourceFileRole = "PRIMARY" | "COVER" | "ASSET" | "ATTACHMENT";

export type InteractiveResourceFileSummary = {
  id: string;
  projectId: string;
  resourceId: string;
  fileRole: InteractiveResourceFileRole;
  originalFileName: string;
  storedFileName: string;
  mimeType: string;
  fileSize: number;
  storageProvider: string;
  storageKey: string;
  checksum?: string;
  versionNo: number;
  isActive: boolean;
  note?: string;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
};

export type InteractiveResourceFileDetail = InteractiveResourceFileSummary;

export type InteractiveResourceFileUploadInput = {
  resourceId: string;
  file: File;
  fileRole: InteractiveResourceFileRole;
  versionNo?: number;
  checksum?: string;
  activate?: boolean;
  note?: string;
};

export type InteractiveResourcePreviewConfig = {
  resourceId: string;
  resourceType: InteractiveResourceType;
  previewSupported: boolean;
  previewMode: PreviewMode;
  embedAllowed: boolean;
  previewUrl?: string;
  accessLink?: AccessLink;
  coverImageUrl?: string;
  previewAspectRatio?: string;
  launchInNewTab: boolean;
  title: string;
  description?: string;
  metadata?: Record<string, unknown>;
};

export type InteractiveResourceListParams = ListQuery & {
  keyword?: string;
  status?: InteractiveResourceStatus;
  resourceType?: InteractiveResourceType;
};

export type InteractiveResourceCreateInput = {
  projectId: string;
  resourceType: InteractiveResourceType;
  title: string;
  description?: string;
  coverImageUrl?: string;
  launchUrl?: string;
  previewUrl?: string;
  previewMode?: PreviewMode;
  previewSupported?: boolean;
  previewAspectRatio?: string;
  previewTitle?: string;
  previewDescription?: string;
  embedAllowed?: boolean;
  launchInNewTab?: boolean;
  sourcePlatform: InteractiveSourcePlatform;
  tags?: string[];
  metadata?: Record<string, unknown>;
  status?: InteractiveResourceStatus;
};

export type InteractiveResourceUpdateInput = {
  title?: string;
  description?: string;
  coverImageUrl?: string;
  launchUrl?: string;
  previewUrl?: string;
  previewMode?: PreviewMode;
  previewSupported?: boolean;
  previewAspectRatio?: string;
  previewTitle?: string;
  previewDescription?: string;
  embedAllowed?: boolean;
  launchInNewTab?: boolean;
  tags?: string[];
  metadata?: Record<string, unknown>;
  status?: InteractiveResourceStatus;
};

export type AccessLink = {
  url: string;
  method: "GET";
  provider?: string;
  accessType?: string;
  expireAt?: string;
  expiresAt: string;
};

export type CommandCapability = {
  available: boolean;
  command?: string;
  resolvedPath?: string;
};

export type ProviderModes = {
  objectStorage?: string;
  search?: string;
  parseEngine?: string;
  pdfExtractor?: string;
  generationEngine?: string;
  ai?: string;
  coursewareRenderer?: string;
  sessionStore?: string;
};

export type PptEnvironment = {
  status: string;
  runningInStubMode: boolean;
  realRendererConfigured: boolean;
  realPptxReady: boolean;
  coursewareRendererProvider?: string;
  pptmasterBaseUrl?: string;
  pptmasterVersion?: string;
  missingDependencies?: string[];
  recommendation?: string;
};

export type SystemCapabilities = {
  activeProfiles: string[];
  demoMode: boolean;
  providers: ProviderModes;
  ppt: PptEnvironment;
};

export type HealthDependencies = {
  database?: string;
  redis?: string;
  objectStorage?: string;
  searchEngine?: string;
};

export type HealthStatus = {
  service: string;
  status: string;
  checkedAt: string;
  dependencies?: HealthDependencies;
};

export type AiDiagnostics = {
  status: string;
  runningInMockMode: boolean;
  configured: boolean;
  provider?: string;
  baseUrl?: string;
  apiKeyConfigured: boolean;
  timeoutMs: number;
  connectTimeoutMs: number;
  readTimeoutMs: number;
  healthEndpoint?: string;
  healthHttpStatus?: number;
  ready: boolean;
  missing?: string[];
  detail?: string;
  recommendation?: string;
};

export type ObjectStorageDiagnostics = {
  status: string;
  runningInStubMode: boolean;
  configured: boolean;
  healthy: boolean;
  provider?: string;
  endpoint?: string;
  publicEndpoint?: string;
  bucket?: string;
  accessLinkSupported: boolean;
  officePreviewReady: boolean;
  recommendation?: string;
};

export type MediaProcessingDiagnostics = {
  status: string;
  parseEngineProvider?: string;
  ffmpegProvider?: string;
  realFfmpegConfigured: boolean;
  ffmpegCommand?: string;
  ffmpeg?: CommandCapability;
  asrProvider?: string;
  asrApiKeyConfigured: boolean;
  asrBaseHttpUrl?: string;
  publicObjectStorageRequired: boolean;
  batchAsrReady: boolean;
  realtimeEnabled: boolean;
  realtimeProvider?: string;
  realtimeApiKeyConfigured: boolean;
  realtimeBaseWebsocketUrl?: string;
  realtimeAsrReady: boolean;
  missingDependencies?: string[];
  recommendation?: string;
};

export type AiUnderstandInput = {
  instruction: string;
  turns?: string[];
  fields?: {
    subject?: string;
    topic?: string;
    gradeLevel?: string;
    durationMinutes?: number;
    goals?: string;
  };
};

export type AiUnderstandingResult = {
  success: boolean;
  structuredParams?: Record<string, unknown>;
  resultSummary?: string;
  warnings?: string[];
  errorCode?: string;
  errorMessage?: string;
};
