export type PatcherRunnerKind = 'github-actions' | 'backend';

export type PatcherSourceMode = 'latest_payload' | 'build_repo' | 'upload';

export type PatcherJobStatus =
  | 'queued'
  | 'in_progress'
  | 'completed'
  | 'failed'
  | 'cancelled';

export interface PatcherStep {
  name: string;
  status: 'queued' | 'in_progress' | 'completed' | 'skipped' | 'failed';
  conclusion: string | null;
  startedAt?: string | null;
  completedAt?: string | null;
}

export interface PatcherArtifactMeta {
  name: string;
  sizeBytes: number;
  sha256: string;
  valid: boolean;
  details: string;
  downloadUrl: string;
}

export interface PatcherMarkerCheck {
  name: string;
  found: boolean;
}

export interface PatcherJob {
  jobId: string;
  runner: PatcherRunnerKind;
  sourceMode: PatcherSourceMode;
  patcherTag: string;
  status: PatcherJobStatus;
  conclusion: string | null;
  createdAt: string;
  updatedAt: string;
  uploadedName?: string;
  apkName?: string;
  apkSizeBytes?: number;
  patcherResolvedVersion?: string;
  runId?: number;
  runUrl?: string;
  stagingTag?: string;
  steps: PatcherStep[];
  files: PatcherArtifactMeta[];
  bundleUrl?: string;
  bundleSizeBytes?: number;
  apkUrl?: string;
  apkArtifactSizeBytes?: number;
  logUrl?: string;
  patcherLog?: string;
  markerChecks: PatcherMarkerCheck[];
  verified: boolean;
  error?: string;
}

export interface PatcherStatus {
  runner: PatcherRunnerKind;
  availableRunners: PatcherRunnerKind[];
  ready: boolean;
  message: string;
  github?: {
    repo: string;
    branch: string;
    workflowFile: string;
    repoAccessible: boolean;
    repoPrivate: boolean | null;
    workflowInstalled: boolean;
    payloadWorkflowInstalled: boolean;
    tokenConfigured: boolean;
    latestPayloadRunId: number | null;
    latestPayloadRunAt: string | null;
  };
  backend?: {
    configured: boolean;
    endpointHost: string | null;
    tokenConfigured: boolean;
    javaVersion?: string;
    patcherVersion?: string;
  };
  latestJob: PatcherJob | null;
}

export interface PatcherStartInput {
  sourceMode: PatcherSourceMode;
  patcherTag?: string;
  uploadedFilePath?: string;
  uploadedOriginalName?: string;
}

export interface PatcherArtifactStream {
  filePath: string;
  filename: string;
  contentType: string;
}

export interface PatcherRunner {
  readonly kind: PatcherRunnerKind;
  getStatus(): Promise<PatcherStatus>;
  startJob(input: PatcherStartInput): Promise<PatcherJob>;
  getJob(jobId: string): Promise<PatcherJob | null>;
  listJobs(): Promise<PatcherJob[]>;
  openArtifact(jobId: string, filename: string): Promise<PatcherArtifactStream | null>;
  cancelJob(jobId: string): Promise<PatcherJob | null>;
}
