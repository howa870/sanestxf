import crypto from 'crypto';
import fs from 'fs';
import path from 'path';
import type {
  PatcherArtifactMeta,
  PatcherArtifactStream,
  PatcherJob,
  PatcherJobStatus,
  PatcherRunner,
  PatcherStartInput,
  PatcherStatus,
  PatcherStep,
} from '../types';
import {
  contentTypeForArtifact,
  extractAllowlistedArtifactZip,
  extractAndValidateApk,
  isValidArtifactName,
  isValidBranch,
  isValidJobId,
  isValidPatcherTag,
  isValidRepo,
  isValidStagingTag,
  isValidWorkflowFile,
  safeResolveUnder,
  verifyAndBundleCsrcDir,
} from '../verify';

const GH_API = 'https://api.github.com';
const DEFAULT_REPO = 'howa870/sanestxf';
const DEFAULT_BRANCH = 'main';
const DEFAULT_WORKFLOW = 'run_safsata_patcher.yml';
const PAYLOAD_WORKFLOW = 'build_safsata_apk.yml';
const CSRC_RELEASE_TAG = 'safsata-csrc-latest';

interface GitHubConfig {
  repo: string;
  branch: string;
  workflowFile: string;
  token: string;
}

interface GitHubWorkflowList {
  workflows?: { name: string; path: string; state: string }[];
}

interface GitHubRunSummary {
  id: number;
  name?: string;
  display_title?: string;
  status: string;
  conclusion: string | null;
  html_url: string;
  created_at: string;
  updated_at: string;
}

interface GitHubRunsResponse {
  workflow_runs?: GitHubRunSummary[];
}

interface GitHubJobsResponse {
  jobs?: {
    id: number;
    name: string;
    status: string;
    conclusion: string | null;
    steps?: {
      name: string;
      status: string;
      conclusion: string | null;
      started_at?: string | null;
      completed_at?: string | null;
    }[];
  }[];
}

interface GitHubArtifactsResponse {
  artifacts?: {
    id: number;
    name: string;
    size_in_bytes: number;
    expired: boolean;
    archive_download_url: string;
  }[];
}

interface GitHubReleaseAsset {
  id: number;
  name: string;
  size: number;
  url: string;
}

interface GitHubReleaseResponse {
  id: number;
  tag_name: string;
  upload_url: string;
  assets?: GitHubReleaseAsset[];
}

function readConfig(): GitHubConfig {
  const repo = (process.env.PATCHER_GH_REPO || DEFAULT_REPO).trim();
  const branch = (process.env.PATCHER_GH_BRANCH || DEFAULT_BRANCH).trim();
  const workflowFile = (process.env.PATCHER_GH_WORKFLOW || DEFAULT_WORKFLOW).trim();
  const token = (process.env.GITHUB_TOKEN || '').trim();

  if (!isValidRepo(repo)) {
    throw new Error('Invalid PATCHER_GH_REPO format. Expected owner/repo.');
  }
  if (!isValidBranch(branch)) {
    throw new Error('Invalid PATCHER_GH_BRANCH format.');
  }
  if (!isValidWorkflowFile(workflowFile)) {
    throw new Error('Invalid PATCHER_GH_WORKFLOW filename.');
  }

  return { repo, branch, workflowFile, token };
}

function mapRunStatus(status: string, conclusion: string | null): PatcherJobStatus {
  if (status === 'completed') {
    if (conclusion === 'success') return 'completed';
    if (conclusion === 'cancelled') return 'cancelled';
    return 'failed';
  }
  if (status === 'in_progress') return 'in_progress';
  return 'queued';
}

function mapStepStatus(status: string, conclusion: string | null): PatcherStep['status'] {
  if (status === 'completed') {
    if (conclusion === 'skipped') return 'skipped';
    if (conclusion === 'success') return 'completed';
    return 'failed';
  }
  if (status === 'in_progress') return 'in_progress';
  return 'queued';
}

export class GitHubActionsRunner implements PatcherRunner {
  readonly kind = 'github-actions' as const;
  private readonly jobsDir: string;
  private readonly runsDir: string;
  private readonly downloading = new Set<string>();

  constructor(workRoot: string) {
    this.jobsDir = path.join(workRoot, 'jobs');
    this.runsDir = path.join(workRoot, 'runs');
    fs.mkdirSync(this.jobsDir, { recursive: true });
    fs.mkdirSync(this.runsDir, { recursive: true });
  }

  private ghHeaders(token: string, accept = 'application/vnd.github+json'): Record<string, string> {
    const headers: Record<string, string> = {
      Accept: accept,
      'User-Agent': 'SAFSATA-Patcher-Runner/1.0',
      'X-GitHub-Api-Version': '2022-11-28',
    };
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }
    return headers;
  }

  private async ghFetchJson<T>(url: string, token: string, init: RequestInit = {}): Promise<T> {
    const res = await fetch(url, {
      ...init,
      headers: {
        ...this.ghHeaders(token),
        ...(init.headers as Record<string, string> | undefined),
      },
      signal: AbortSignal.timeout(25000),
    });
    if (!res.ok) {
      const text = (await res.text()).slice(0, 400);
      throw new Error(`GitHub API ${res.status}: ${text || res.statusText}`);
    }
    return (await res.json()) as T;
  }

  private jobFilePath(jobId: string): string {
    if (!isValidJobId(jobId)) {
      throw new Error('Invalid job ID.');
    }
    return safeResolveUnder(this.jobsDir, `${jobId}.json`);
  }

  private saveJob(job: PatcherJob): void {
    fs.mkdirSync(this.jobsDir, { recursive: true });
    fs.writeFileSync(this.jobFilePath(job.jobId), JSON.stringify(job, null, 2), 'utf8');
  }

  private readJob(jobId: string): PatcherJob | null {
    try {
      const file = this.jobFilePath(jobId);
      if (!fs.existsSync(file)) return null;
      return JSON.parse(fs.readFileSync(file, 'utf8')) as PatcherJob;
    } catch {
      return null;
    }
  }

  private readAllLocalJobs(): PatcherJob[] {
    try {
      return fs
        .readdirSync(this.jobsDir)
        .filter((f) => /^[a-f0-9]{16}\.json$/.test(f))
        .map((f) => {
          try {
            return JSON.parse(fs.readFileSync(safeResolveUnder(this.jobsDir, f), 'utf8')) as PatcherJob;
          } catch {
            return null;
          }
        })
        .filter((j): j is PatcherJob => j !== null)
        .sort((a, b) => (b.createdAt > a.createdAt ? 1 : -1));
    } catch {
      return [];
    }
  }

  private async deleteStagingRelease(cfg: GitHubConfig, tag: string): Promise<void> {
    if (!cfg.token || !isValidStagingTag(tag)) return;
    try {
      const rel = await this.ghFetchJson<GitHubReleaseResponse>(
        `${GH_API}/repos/${cfg.repo}/releases/tags/${encodeURIComponent(tag)}`,
        cfg.token,
      );
      await fetch(`${GH_API}/repos/${cfg.repo}/releases/${rel.id}`, {
        method: 'DELETE',
        headers: this.ghHeaders(cfg.token),
        signal: AbortSignal.timeout(15000),
      });
      await fetch(`${GH_API}/repos/${cfg.repo}/git/refs/tags/${encodeURIComponent(tag)}`, {
        method: 'DELETE',
        headers: this.ghHeaders(cfg.token),
        signal: AbortSignal.timeout(15000),
      });
    } catch {
      // Best-effort cleanup; workflow also runs cleanup in `if: always()`.
    }
  }

  private async uploadStagingAsset(
    cfg: GitHubConfig,
    jobId: string,
    apkPath: string,
  ): Promise<{ tag: string }> {
    const tag = `safsata-staging-${jobId}`;
    const release = await this.ghFetchJson<GitHubReleaseResponse>(
      `${GH_API}/repos/${cfg.repo}/releases`,
      cfg.token,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          tag_name: tag,
          target_commitish: cfg.branch,
          name: `SAFSATA Staging ${jobId}`,
          body: 'Temporary staging asset for GitHub Actions csrc processing. Auto-deleted after completion.',
          prerelease: true,
          draft: false,
        }),
      },
    );

    try {
      const uploadBase = release.upload_url.replace(/\{.*$/, '');
      const fileBuf = fs.readFileSync(apkPath);
      const uploadRes = await fetch(`${uploadBase}?name=safsata_payload.apk`, {
        method: 'POST',
        headers: {
          ...this.ghHeaders(cfg.token),
          'Content-Type': 'application/vnd.android.package-archive',
          'Content-Length': String(fileBuf.byteLength),
        },
        body: fileBuf,
        signal: AbortSignal.timeout(120000),
      });
      if (!uploadRes.ok) {
        const text = (await uploadRes.text()).slice(0, 400);
        throw new Error(`Staging asset upload failed (${uploadRes.status}): ${text}`);
      }
      return { tag };
    } catch (err) {
      await this.deleteStagingRelease(cfg, tag);
      throw err;
    }
  }

  private async downloadArtifactZip(token: string, url: string, outZipPath: string): Promise<void> {
    // Request GitHub's artifact endpoint with auth but manual redirect so the token
    // is never forwarded to the signed blob storage redirect URL.
    const first = await fetch(url, {
      headers: this.ghHeaders(token),
      redirect: 'manual',
      signal: AbortSignal.timeout(30000),
    });

    let targetRes: Response;
    if (first.status >= 300 && first.status < 400) {
      const loc = first.headers.get('location');
      if (!loc) {
        throw new Error('GitHub artifact redirect missing Location header.');
      }
      const parsed = new URL(loc);
      if (parsed.protocol !== 'https:') {
        throw new Error('Refusing non-HTTPS artifact redirect.');
      }
      targetRes = await fetch(parsed.toString(), {
        signal: AbortSignal.timeout(120000),
      });
    } else {
      targetRes = first;
    }

    if (!targetRes.ok) {
      throw new Error(`Failed to download artifact ZIP (HTTP ${targetRes.status}).`);
    }

    const buf = Buffer.from(await targetRes.arrayBuffer());
    fs.writeFileSync(outZipPath, buf);
  }

  private async downloadReleaseAsset(token: string, assetUrl: string, outPath: string): Promise<void> {
    // Request GitHub's release asset API endpoint with auth and manual redirect so
    // GITHUB_TOKEN is never forwarded to the signed blob storage redirect URL.
    const first = await fetch(assetUrl, {
      headers: this.ghHeaders(token, 'application/octet-stream'),
      redirect: 'manual',
      signal: AbortSignal.timeout(30000),
    });

    let targetRes: Response;
    if (first.status >= 300 && first.status < 400) {
      const loc = first.headers.get('location');
      if (!loc) {
        throw new Error('GitHub release asset redirect missing Location header.');
      }
      const parsed = new URL(loc);
      if (parsed.protocol !== 'https:') {
        throw new Error('Refusing non-HTTPS release asset redirect.');
      }
      targetRes = await fetch(parsed.toString(), {
        signal: AbortSignal.timeout(120000),
      });
    } else {
      targetRes = first;
    }

    if (!targetRes.ok) {
      throw new Error(`Failed to download release asset (HTTP ${targetRes.status}).`);
    }

    const buf = Buffer.from(await targetRes.arrayBuffer());
    fs.writeFileSync(outPath, buf);
  }

  private async tryMaterializeFromRelease(
    cfg: GitHubConfig,
    job: PatcherJob,
    extractedDir: string,
  ): Promise<{ matched: boolean; mismatchJobId?: string }> {
    let release: GitHubReleaseResponse;
    try {
      release = await this.ghFetchJson<GitHubReleaseResponse>(
        `${GH_API}/repos/${cfg.repo}/releases/tags/${encodeURIComponent(CSRC_RELEASE_TAG)}`,
        cfg.token,
      );
    } catch {
      return { matched: false };
    }

    const assets = release.assets || [];
    const byName = new Map(assets.map((a) => [a.name, a]));
    const required = ['ifl_sources.zip', 'ifl_resources.zip', 'ifl_data.xml'];
    if (!required.every((name) => byName.has(name))) {
      return { matched: false };
    }

    const manifestAsset = byName.get('manifest.json');
    if (manifestAsset) {
      const manifestTmp = safeResolveUnder(extractedDir, 'manifest.json');
      await this.downloadReleaseAsset(cfg.token, manifestAsset.url, manifestTmp);
      try {
        const manifest = JSON.parse(fs.readFileSync(manifestTmp, 'utf8')) as { jobId?: string };
        if (manifest.jobId && manifest.jobId !== job.jobId) {
          try {
            fs.unlinkSync(manifestTmp);
          } catch {
            // ignore cleanup
          }
          return { matched: false, mismatchJobId: manifest.jobId };
        }
      } catch {
        // Keep going; final verification checks all required outputs.
      }
    }

    const toDownload = [
      'ifl_sources.zip',
      'ifl_resources.zip',
      'ifl_data.xml',
      'safsata_csrc_bundle.zip',
      'patcher.log',
      'safsata_payload.apk',
    ];
    for (const name of toDownload) {
      const asset = byName.get(name);
      if (!asset) continue;
      const target = safeResolveUnder(extractedDir, name);
      try {
        await this.downloadReleaseAsset(cfg.token, asset.url, target);
      } catch (err) {
        if (required.includes(name)) {
          throw err;
        }
        // Optional assets (APK / log / prebuilt bundle) do not fail core csrc verification.
      }
    }

    return { matched: true };
  }

  private async materializeAndVerifyArtifacts(cfg: GitHubConfig, job: PatcherJob): Promise<void> {
    if (!job.runId || !cfg.token || this.downloading.has(job.jobId)) return;
    this.downloading.add(job.jobId);
    try {
      const jobDir = safeResolveUnder(this.runsDir, job.jobId);
      const extractedDir = safeResolveUnder(jobDir, 'extracted');
      fs.mkdirSync(extractedDir, { recursive: true });

      // Primary path: rolling GitHub Release published by run_safsata_patcher.yml.
      const releaseRes = await this.tryMaterializeFromRelease(cfg, job, extractedDir);

      // Fallback path: legacy GitHub Actions artifacts (for older runs before Release migration).
      if (!releaseRes.matched) {
        const artifactsRes = await this.ghFetchJson<GitHubArtifactsResponse>(
          `${GH_API}/repos/${cfg.repo}/actions/runs/${job.runId}/artifacts`,
          cfg.token,
        );
        const list = artifactsRes.artifacts || [];
        const outArtifact = list.find((a) => a.name === 'safsata-csrc-outputs' && !a.expired);
        const apkArtifact = list.find((a) => a.name === 'safsata-payload-apk' && !a.expired);

        if (!outArtifact) {
          job.status = 'failed';
          job.error = releaseRes.mismatchJobId
            ? `Release ${CSRC_RELEASE_TAG} belongs to a newer job (${releaseRes.mismatchJobId.slice(0, 8)}), and legacy artifact is unavailable.`
            : `Workflow succeeded but neither Release ${CSRC_RELEASE_TAG} nor legacy safsata-csrc-outputs artifact is available.`;
          job.updatedAt = new Date().toISOString();
          this.saveJob(job);
          return;
        }

        const outZip = safeResolveUnder(jobDir, 'gh_outputs.zip');
        await this.downloadArtifactZip(cfg.token, outArtifact.archive_download_url, outZip);
        await extractAllowlistedArtifactZip(outZip, extractedDir);
        try {
          fs.unlinkSync(outZip);
        } catch {
          // ignore cleanup
        }

        if (apkArtifact) {
          const apkZip = safeResolveUnder(jobDir, 'gh_apk.zip');
          try {
            await this.downloadArtifactZip(cfg.token, apkArtifact.archive_download_url, apkZip);
            await extractAllowlistedArtifactZip(apkZip, extractedDir);
          } catch {
            // Keep csrc outputs even if optional APK artifact fails
          } finally {
            try {
              if (fs.existsSync(apkZip)) fs.unlinkSync(apkZip);
            } catch {
              // ignore cleanup
            }
          }
        }
      }

      // Re-verify all 3 core csrc outputs locally before marking verified
      const verified = await verifyAndBundleCsrcDir(extractedDir, true);
      const manifestPath = path.join(extractedDir, 'manifest.json');
      if (fs.existsSync(manifestPath)) {
        try {
          const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8')) as {
            apkName?: string;
            apkSizeBytes?: number;
            patcherTag?: string;
          };
          if (manifest.apkName) job.apkName = manifest.apkName;
          if (manifest.apkSizeBytes) job.apkSizeBytes = manifest.apkSizeBytes;
          if (manifest.patcherTag) job.patcherResolvedVersion = manifest.patcherTag;
        } catch {
          // ignore optional manifest fields
        }
      }

      const filesMeta: PatcherArtifactMeta[] = verified.files.map((f) => ({
        name: f.name,
        sizeBytes: f.sizeBytes,
        sha256: f.sha256,
        valid: f.valid,
        details: f.details,
        downloadUrl: `/api/patcher/jobs/${job.jobId}/artifacts/${f.name}`,
      }));

      job.files = filesMeta;
      job.markerChecks = verified.markers;
      job.bundleUrl = `/api/patcher/jobs/${job.jobId}/artifacts/safsata_csrc_bundle.zip`;
      job.bundleSizeBytes = verified.bundleSizeBytes;

      const apkPath = path.join(extractedDir, 'safsata_payload.apk');
      if (fs.existsSync(apkPath)) {
        job.apkUrl = `/api/patcher/jobs/${job.jobId}/artifacts/safsata_payload.apk`;
        job.apkArtifactSizeBytes = fs.statSync(apkPath).size;
      }

      const logPath = path.join(extractedDir, 'patcher.log');
      if (fs.existsSync(logPath)) {
        job.logUrl = `/api/patcher/jobs/${job.jobId}/artifacts/patcher.log`;
        const logText = fs.readFileSync(logPath, 'utf8');
        job.patcherLog = logText.slice(-3000);
      }

      const missingMarkers = verified.markers.filter((m) => !m.found).map((m) => m.name);
      job.verified = filesMeta.every((f) => f.valid) && missingMarkers.length === 0;
      job.updatedAt = new Date().toISOString();
      if (!job.verified) {
        job.status = 'failed';
        job.error = missingMarkers.length > 0
          ? `Output verification failed: stale or missing Smali markers (${missingMarkers.join(', ')}).`
          : 'Output verification failed on server.';
      }
      this.saveJob(job);
    } catch (err) {
      job.status = 'failed';
      job.verified = false;
      job.error = err instanceof Error ? err.message : String(err);
      job.updatedAt = new Date().toISOString();
      this.saveJob(job);
    } finally {
      this.downloading.delete(job.jobId);
    }
  }

  private async syncJobWithGitHub(cfg: GitHubConfig, job: PatcherJob): Promise<PatcherJob> {
    if (job.verified && (job.status === 'completed' || job.status === 'cancelled')) {
      return job;
    }
    if (job.status === 'failed' && job.conclusion && job.conclusion !== 'success') {
      return job;
    }

    try {
      // 1. Find matching GitHub Actions run by jobId in display_title
      if (!job.runId) {
        const runs = await this.ghFetchJson<GitHubRunsResponse>(
          `${GH_API}/repos/${cfg.repo}/actions/workflows/${encodeURIComponent(cfg.workflowFile)}/runs?per_page=20`,
          cfg.token,
        );
        const match = (runs.workflow_runs || []).find(
          (r) =>
            (r.display_title && r.display_title.includes(job.jobId)) ||
            (r.name && r.name.includes(job.jobId)),
        );
        if (match) {
          job.runId = match.id;
          job.runUrl = match.html_url;
          job.status = mapRunStatus(match.status, match.conclusion);
          job.conclusion = match.conclusion;
          job.updatedAt = new Date().toISOString();
          this.saveJob(job);
        } else {
          return job;
        }
      }

      // 2. Refresh run + steps
      const run = await this.ghFetchJson<GitHubRunSummary>(
        `${GH_API}/repos/${cfg.repo}/actions/runs/${job.runId}`,
        cfg.token,
      );
      job.runUrl = run.html_url;
      job.conclusion = run.conclusion;
      job.status = mapRunStatus(run.status, run.conclusion);

      const jobsRes = await this.ghFetchJson<GitHubJobsResponse>(
        `${GH_API}/repos/${cfg.repo}/actions/runs/${job.runId}/jobs`,
        cfg.token,
      );
      const firstJob = jobsRes.jobs?.[0];
      if (firstJob?.steps) {
        job.steps = firstJob.steps.map((s) => ({
          name: s.name,
          status: mapStepStatus(s.status, s.conclusion),
          conclusion: s.conclusion,
          startedAt: s.started_at ?? null,
          completedAt: s.completed_at ?? null,
        }));
        const failedStep = firstJob.steps.find(
          (s) => s.status === 'completed' && s.conclusion && s.conclusion !== 'success' && s.conclusion !== 'skipped',
        );
        if (failedStep && job.status === 'failed') {
          job.error = `Step failed: ${failedStep.name} (${failedStep.conclusion})`;
        }
      }

      if (job.status === 'failed' && !job.error) {
        job.error = `Workflow finished with conclusion: ${job.conclusion || 'failure'}.`;
      }

      job.updatedAt = new Date().toISOString();
      this.saveJob(job);

      // 3. When GitHub Actions succeeded, download & re-verify artifacts locally
      if (job.status === 'completed' && !job.verified) {
        if (cfg.token) {
          await this.materializeAndVerifyArtifacts(cfg, job);
        } else {
          job.error =
            'Workflow completed on GitHub, but GITHUB_TOKEN is not configured on the server to download and verify artifacts.';
          this.saveJob(job);
        }
      }
    } catch (err) {
      // Keep last known job state, attach transient warning only if not yet verified
      if (!job.verified) {
        job.error = err instanceof Error ? err.message : String(err);
      }
    }

    return job;
  }

  async getStatus(): Promise<PatcherStatus> {
    const cfg = readConfig();
    const tokenConfigured = Boolean(cfg.token);

    let repoAccessible = false;
    let repoPrivate: boolean | null = null;
    let workflowInstalled = false;
    let payloadWorkflowInstalled = false;
    let latestPayloadRunId: number | null = null;
    let latestPayloadRunAt: string | null = null;
    let errorDetail: string | null = null;

    try {
      const repoInfo = await this.ghFetchJson<{ private?: boolean }>(
        `${GH_API}/repos/${cfg.repo}`,
        cfg.token,
      );
      repoAccessible = true;
      repoPrivate = typeof repoInfo.private === 'boolean' ? repoInfo.private : null;

      const wfRes = await this.ghFetchJson<GitHubWorkflowList>(
        `${GH_API}/repos/${cfg.repo}/actions/workflows`,
        cfg.token,
      );
      const workflows = wfRes.workflows || [];
      workflowInstalled = workflows.some(
        (w) => w.path === `.github/workflows/${cfg.workflowFile}` && w.state === 'active',
      );
      payloadWorkflowInstalled = workflows.some(
        (w) => w.path === `.github/workflows/${PAYLOAD_WORKFLOW}` && w.state === 'active',
      );

      if (payloadWorkflowInstalled) {
        const payloadRuns = await this.ghFetchJson<GitHubRunsResponse>(
          `${GH_API}/repos/${cfg.repo}/actions/workflows/${encodeURIComponent(PAYLOAD_WORKFLOW)}/runs?status=success&per_page=1`,
          cfg.token,
        );
        const latest = payloadRuns.workflow_runs?.[0];
        if (latest) {
          latestPayloadRunId = latest.id;
          latestPayloadRunAt = latest.updated_at || latest.created_at;
        }
      }
    } catch (err) {
      errorDetail = err instanceof Error ? err.message : String(err);
    }

    const ready = repoAccessible && workflowInstalled && tokenConfigured;
    let message = 'GitHub Actions runner is ready.';
    if (errorDetail) {
      message = errorDetail;
    } else if (!workflowInstalled) {
      message = `Workflow .github/workflows/${cfg.workflowFile} is not yet pushed to ${cfg.repo}. Sync this project to GitHub first.`;
    } else if (!tokenConfigured) {
      message = 'Workflow detected on GitHub, but GITHUB_TOKEN is not configured on the server (required to dispatch runs and download verified artifacts).';
    }

    const jobs = this.readAllLocalJobs();

    return {
      runner: this.kind,
      availableRunners: ['github-actions', 'backend'],
      ready,
      message,
      github: {
        repo: cfg.repo,
        branch: cfg.branch,
        workflowFile: cfg.workflowFile,
        repoAccessible,
        repoPrivate,
        workflowInstalled,
        payloadWorkflowInstalled,
        tokenConfigured,
        latestPayloadRunId,
        latestPayloadRunAt,
      },
      latestJob: jobs[0] ?? null,
    };
  }

  async startJob(input: PatcherStartInput): Promise<PatcherJob> {
    const cfg = readConfig();
    if (!cfg.token) {
      throw new Error(
        'GITHUB_TOKEN is not configured on the server. Add a fine-grained token (actions:write, contents:write for staging) to server environment variables to run GitHub Actions.',
      );
    }

    const patcherTag = (input.patcherTag || 'latest').trim();
    if (!isValidPatcherTag(patcherTag)) {
      throw new Error('Invalid patcherTag. Use "latest" or a version tag like "v4.7.0".');
    }

    const jobId = crypto.randomBytes(8).toString('hex');
    const now = new Date().toISOString();
    let stagingTag = '';
    let apkName: string | undefined;
    let apkSizeBytes: number | undefined;
    let workflowSourceMode: 'latest_payload' | 'build_repo' | 'staging_release';

    if (input.sourceMode === 'upload') {
      if (!input.uploadedFilePath || !input.uploadedOriginalName) {
        throw new Error('No file uploaded for upload mode.');
      }
      const ext = path.extname(input.uploadedOriginalName).toLowerCase();
      const jobWorkDir = safeResolveUnder(this.runsDir, jobId);
      fs.mkdirSync(jobWorkDir, { recursive: true });
      const apkPath = safeResolveUnder(jobWorkDir, 'input_payload.apk');

      try {
        const validated = await extractAndValidateApk(input.uploadedFilePath, ext, apkPath);
        apkName = validated.apkName;
        apkSizeBytes = validated.apkSizeBytes;

        const staged = await this.uploadStagingAsset(cfg, jobId, apkPath);
        stagingTag = staged.tag;
        workflowSourceMode = 'staging_release';
      } finally {
        try {
          if (fs.existsSync(apkPath)) fs.unlinkSync(apkPath);
        } catch {
          // ignore cleanup
        }
      }
    } else if (input.sourceMode === 'latest_payload') {
      workflowSourceMode = 'latest_payload';
    } else {
      workflowSourceMode = 'build_repo';
    }

    try {
      const dispatchRes = await fetch(
        `${GH_API}/repos/${cfg.repo}/actions/workflows/${encodeURIComponent(cfg.workflowFile)}/dispatches`,
        {
          method: 'POST',
          headers: {
            ...this.ghHeaders(cfg.token),
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({
            ref: cfg.branch,
            inputs: {
              job_id: jobId,
              source_mode: workflowSourceMode,
              staging_tag: stagingTag,
              patcher_tag: patcherTag,
            },
          }),
          signal: AbortSignal.timeout(25000),
        },
      );

      if (!dispatchRes.ok) {
        const text = (await dispatchRes.text()).slice(0, 400);
        throw new Error(`Failed to dispatch GitHub Actions workflow (${dispatchRes.status}): ${text}`);
      }
    } catch (err) {
      if (stagingTag) {
        await this.deleteStagingRelease(cfg, stagingTag);
      }
      throw err;
    }

    const job: PatcherJob = {
      jobId,
      runner: this.kind,
      sourceMode: input.sourceMode,
      patcherTag,
      status: 'queued',
      conclusion: null,
      createdAt: now,
      updatedAt: now,
      uploadedName: input.uploadedOriginalName ? path.basename(input.uploadedOriginalName) : undefined,
      apkName,
      apkSizeBytes,
      stagingTag: stagingTag || undefined,
      steps: [],
      files: [],
      markerChecks: [],
      verified: false,
    };

    this.saveJob(job);
    return job;
  }

  async getJob(jobId: string): Promise<PatcherJob | null> {
    const job = this.readJob(jobId);
    if (!job) return null;
    if (job.runner !== this.kind) return job;

    const cfg = readConfig();
    return this.syncJobWithGitHub(cfg, job);
  }

  async listJobs(): Promise<PatcherJob[]> {
    const jobs = this.readAllLocalJobs().slice(0, 15);
    const cfg = readConfig();
    const out: PatcherJob[] = [];
    for (const j of jobs) {
      if (
        j.runner === this.kind &&
        (j.status === 'queued' || j.status === 'in_progress' || (!j.verified && j.conclusion === 'success'))
      ) {
        out.push(await this.syncJobWithGitHub(cfg, j));
      } else {
        out.push(j);
      }
    }
    return out;
  }

  async openArtifact(jobId: string, filename: string): Promise<PatcherArtifactStream | null> {
    if (!isValidJobId(jobId) || !isValidArtifactName(filename)) {
      return null;
    }
    const target = safeResolveUnder(this.runsDir, jobId, 'extracted', filename);
    if (!fs.existsSync(target) || !fs.statSync(target).isFile()) {
      return null;
    }
    return {
      filePath: target,
      filename,
      contentType: contentTypeForArtifact(filename),
    };
  }

  async cancelJob(jobId: string): Promise<PatcherJob | null> {
    const job = this.readJob(jobId);
    if (!job) return null;
    const cfg = readConfig();
    if (!cfg.token) {
      throw new Error('GITHUB_TOKEN is not configured on the server.');
    }
    if (job.runId) {
      const res = await fetch(
        `${GH_API}/repos/${cfg.repo}/actions/runs/${job.runId}/cancel`,
        {
          method: 'POST',
          headers: this.ghHeaders(cfg.token),
          signal: AbortSignal.timeout(20000),
        },
      );
      if (!res.ok && res.status !== 202 && res.status !== 409) {
        const text = (await res.text()).slice(0, 300);
        throw new Error(`Failed to cancel workflow run (${res.status}): ${text}`);
      }
    }
    if (job.stagingTag) {
      await this.deleteStagingRelease(cfg, job.stagingTag);
    }
    job.status = 'cancelled';
    job.conclusion = 'cancelled';
    job.updatedAt = new Date().toISOString();
    this.saveJob(job);
    return job;
  }
}
